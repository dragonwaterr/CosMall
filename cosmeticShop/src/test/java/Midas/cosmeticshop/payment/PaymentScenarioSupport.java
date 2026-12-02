package Midas.cosmeticshop.payment;

import Midas.cosmeticshop.support.IntegrationTestSupport;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 결제 재현 테스트 공통: 현재 FE가 호출하는 결제 API 순서와 DB 확인 */
abstract class PaymentScenarioSupport extends IntegrationTestSupport {

    /* 결제가 인정된 것으로 볼 수 있는 결제 기록 상태. 현재 흐름의 PROCESSING·COMPLETED, PG 상태 paid, 개선 후 PAID */
    static final Set<String> ACCEPTED_STATUSES = Set.of("PROCESSING", "COMPLETED", "paid", "PAID");

    record OrderFixture(String token, Long orderId, int amount, String merchantUid) {
    }

    /* FE 규칙대로 정상 금액의 주문을 만든다. PG 결제는 주문의 merchantUid로 등록해야 정상 결제다 */
    OrderFixture createNormalOrder(int productPrice) {
        String token = createUserAndGetToken();
        Long productId = createProduct(productPrice, 0);
        int amount = PaymentTestPrices.orderTotal(productPrice, 1);
        Map<?, ?> response = createOrderResponse(token, productId, 1, productPrice, amount);
        Long orderId = ((Number) response.get("orderId")).longValue();
        // 서버가 주문 번호를 발급하지 않던 개선 전 코드에서는 임의 값을 쓴다
        Object merchantUid = response.get("merchantUid");
        return new OrderFixture(token, orderId, amount, merchantUid != null ? merchantUid.toString() : unique("mid"));
    }

    /* POST /api/payments: 결제창 콜백 직후 FE가 보내는 결제 기록 생성 요청. 결제 기록 id를 반환한다 */
    Long createPaymentRecord(OrderFixture order, String impUid, String merchantUid, long clientAmount) {
        Map<?, ?> body = postJson("/api/payments", order.token(), Map.of(
            "impUid", impUid,
            "merchantUid", merchantUid,
            "orderId", order.orderId(),
            "amount", clientAmount,
            "paymentMethod", "CARD",
            "paymentStatus", "PENDING",
            "buyerName", "구매자",
            "buyerEmail", "buyer@test.com")).getBody();
        Object paymentId = body == null ? null : body.get("paymentId");
        return paymentId == null ? null : ((Number) paymentId).longValue();
    }

    /* POST /api/payments/card: 카드 결제 검증 요청 */
    Map<?, ?> requestCardPayment(OrderFixture order, String impUid, String merchantUid, long clientAmount) {
        return postJson("/api/payments/card", order.token(), Map.of(
            "impUid", impUid,
            "merchantUid", merchantUid,
            "orderId", order.orderId(),
            "amount", clientAmount,
            "buyerName", "구매자",
            "buyerEmail", "buyer@test.com")).getBody();
    }

    /* POST /api/payments/{id}/complete: FE가 마지막에 보내는 결제 완료 요청 */
    Map<?, ?> requestComplete(OrderFixture order, Long paymentId, String status) {
        return postJson("/api/payments/" + paymentId + "/complete", order.token(), Map.of("status", status)).getBody();
    }

    /* POST /api/payments/verify: PG 조회 결과로 결제를 저장하는 확정 요청 */
    Map<?, ?> requestVerify(OrderFixture order, String impUid, String merchantUid) {
        return requestVerify(order.token(), order, impUid, merchantUid);
    }

    Map<?, ?> requestVerify(String token, OrderFixture order, String impUid, String merchantUid) {
        return postJson("/api/payments/verify", token, Map.of(
            "imp_uid", impUid,
            "merchant_uid", merchantUid,
            "order_id", String.valueOf(order.orderId()))).getBody();
    }

    List<String> paymentStatuses(String impUid) {
        return jdbcTemplate.queryForList(
            "SELECT status FROM payment_history WHERE imp_uid = ?", String.class, impUid);
    }

    String orderStatus(OrderFixture order) {
        return jdbcTemplate.queryForObject(
            "SELECT status FROM orders WHERE id = ?", String.class, order.orderId());
    }

    int paymentRowCount(String impUid) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM payment_history WHERE imp_uid = ?", Integer.class, impUid);
    }
}
