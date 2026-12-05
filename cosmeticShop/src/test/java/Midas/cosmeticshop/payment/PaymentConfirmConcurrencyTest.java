package Midas.cosmeticshop.payment;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 같은 결제 확정 요청이 동시에 여러 번 와도 결제 기록은 한 건이어야 하고,
 * 모든 요청이 처음 요청과 같은 결과(성공)를 받아야 한다. 클라이언트 재시도와 버튼 연타를 가정한다.
 */
class PaymentConfirmConcurrencyTest extends PaymentScenarioSupport {

    private static final int CONCURRENT_REQUESTS = 10;
    private static final int ROUNDS = 10;

    @Test
    void 같은_결제_확정_요청이_동시에_와도_결제_기록은_한_건이고_모두_같은_성공_결과를_받는다() throws Exception {
        // PG 조회를 늦춰 동시 요청들의 "조회 → 저장" 구간이 겹치게 한다
        fakePaymentGateway.setLatency(Duration.ofMillis(200));

        List<String> roundSummaries = new ArrayList<>();
        List<String> violations = new ArrayList<>();

        for (int round = 1; round <= ROUNDS; round++) {
            OrderFixture order = createNormalOrder(30_000);
            String impUid = unique("imp");
            String merchantUid = order.merchantUid();
            fakePaymentGateway.registerPaid(impUid, merchantUid, order.amount());

            List<Map<?, ?>> responses = sendConcurrently(() -> requestVerify(order, impUid, merchantUid));

            int rows = paymentRowCount(impUid);
            Map<String, Integer> distribution = distribution(responses);
            roundSummaries.add("round " + round + ": rows=" + rows + ", responses=" + distribution);
            if (rows != 1 || distribution.getOrDefault("success", 0) != CONCURRENT_REQUESTS) {
                violations.add("round " + round);
            }
        }

        // 측정 기록용 출력 (build/test-results 의 system-out 에 남는다)
        roundSummaries.forEach(summary -> System.out.println("[confirm-concurrency] " + summary));

        assertThat(violations)
            .as("결제 기록이 1건이 아니거나 실패 응답이 섞인 라운드%n%s", String.join("\n", roundSummaries))
            .isEmpty();
    }

    private List<Map<?, ?>> sendConcurrently(Callable<Map<?, ?>> request) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Map<?, ?>>> futures = new ArrayList<>();
            for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return request.call();
                }));
            }
            start.countDown();
            List<Map<?, ?>> responses = new ArrayList<>();
            for (Future<Map<?, ?>> future : futures) {
                responses.add(future.get(30, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }

    /* 응답을 success / failure:<오류 메시지 앞부분> 으로 분류해 센다 */
    private Map<String, Integer> distribution(List<Map<?, ?>> responses) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Map<?, ?> response : responses) {
            String key;
            if (response != null && Boolean.TRUE.equals(response.get("success"))) {
                key = "success";
            } else {
                String error = response == null ? "no body" : String.valueOf(response.get("error"));
                key = "failure:" + error.substring(0, Math.min(error.length(), 60));
            }
            counts.merge(key, 1, Integer::sum);
        }
        return counts;
    }
}
