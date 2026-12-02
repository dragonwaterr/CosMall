package Midas.cosmeticshop.support;

import Midas.cosmeticshop.payment.PaymentGatewayClient;
import Midas.cosmeticshop.payment.PaymentGatewayException;
import Midas.cosmeticshop.payment.PgPayment;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 테스트용 PG. 테스트가 imp_uid별 결제 응답(금액·상태)을 직접 등록한다.
 * 등록하지 않은 imp_uid는 실제 PG처럼 조회 실패로 응답한다. 여러 스레드에서 동시에 호출해도 안전하다.
 */
public class FakePaymentGatewayClient implements PaymentGatewayClient {

    private final Map<String, PgPayment> payments = new ConcurrentHashMap<>();
    private final AtomicInteger callCount = new AtomicInteger();
    private volatile Duration latency = Duration.ZERO;

    /* PG에 결제 완료(paid) 건을 등록한다 */
    public void registerPaid(String impUid, String merchantUid, long amount) {
        register(new PgPayment(impUid, merchantUid, BigDecimal.valueOf(amount), "paid"));
    }

    public void register(PgPayment payment) {
        payments.put(payment.impUid(), payment);
    }

    /* 조회 응답 지연. 동시 요청 경합 구간을 넓히는 데 쓴다 */
    public void setLatency(Duration latency) {
        this.latency = latency;
    }

    public int callCount() {
        return callCount.get();
    }

    public void reset() {
        payments.clear();
        callCount.set(0);
        latency = Duration.ZERO;
    }

    @Override
    public PgPayment getPayment(String impUid) {
        callCount.incrementAndGet();
        if (!latency.isZero()) {
            try {
                Thread.sleep(latency.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        PgPayment payment = payments.get(impUid);
        if (payment == null) {
            throw new PaymentGatewayException("존재하지 않는 결제: " + impUid, null);
        }
        return payment;
    }
}
