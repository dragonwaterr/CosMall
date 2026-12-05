package Midas.cosmeticshop.payment;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 결제 상태는 서버가 PG 조회 결과로만 정해야 한다.
 * 요청 본문의 상태 값, PG 상태가 paid가 아닌 결제, 다른 주문의 결제는 인정하지 않는다.
 */
class PaymentStatusDecisionTest extends PaymentScenarioSupport {

    @Test
    void PG_결제가_없는데_요청_본문으로_완료_상태를_보내도_결제를_인정하지_않는다() {
        OrderFixture order = createNormalOrder(30_000);
        String impUid = unique("imp");   // PG에 등록하지 않음 = 결제창을 거치지 않은 요청

        Long paymentId = createPaymentRecord(order, impUid, unique("mid"), order.amount());
        if (paymentId != null) {
            requestComplete(order, paymentId, "COMPLETED");
        }

        // 확정 API로 PG에 없는 imp_uid를 보내도 인정하지 않는다
        requestVerify(order, impUid, order.merchantUid());

        assertThat(paymentStatuses(impUid))
            .as("PG 결제가 없는 결제 기록의 상태")
            .doesNotContainAnyElementsOf(ACCEPTED_STATUSES);
    }

    @Test
    void 결제를_확정하면_주문이_결제_완료_상태가_된다() {
        OrderFixture order = createNormalOrder(30_000);
        String impUid = unique("imp");
        fakePaymentGateway.registerPaid(impUid, order.merchantUid(), order.amount());

        Map<?, ?> response = requestVerify(order, impUid, order.merchantUid());

        assertThat(response.get("success")).as("확정 결과").isEqualTo(true);
        assertThat(orderStatus(order)).as("확정 후 주문 상태").isEqualTo("PAID");
    }

    @Test
    void 이미_결제된_주문을_다른_imp_uid로_확정하면_거부하고_결제_기록을_남기지_않는다() {
        OrderFixture order = createNormalOrder(30_000);
        String first = unique("imp");
        String second = unique("imp");
        fakePaymentGateway.registerPaid(first, order.merchantUid(), order.amount());
        fakePaymentGateway.registerPaid(second, order.merchantUid(), order.amount());
        requestVerify(order, first, order.merchantUid());

        Map<?, ?> response = requestVerify(order, second, order.merchantUid());

        assertThat(response.get("success")).as("두 번째 imp_uid 확정 결과").isEqualTo(false);
        assertThat(paymentRowCount(second)).as("두 번째 imp_uid의 결제 기록 수 (롤백)").isZero();
        assertThat(orderStatus(order)).as("주문 상태").isEqualTo("PAID");
    }

    @Test
    void PG_상태가_paid가_아니면_금액이_맞아도_결제를_인정하지_않는다() {
        OrderFixture order = createNormalOrder(30_000);
        String impUid = unique("imp");
        String merchantUid = order.merchantUid();
        fakePaymentGateway.register(new PgPayment(impUid, merchantUid, BigDecimal.valueOf(order.amount()), "ready"));

        createPaymentRecord(order, impUid, merchantUid, order.amount());
        requestCardPayment(order, impUid, merchantUid, order.amount());

        assertThat(paymentStatuses(impUid))
            .as("PG 상태 ready(미결제)인 결제 기록의 상태")
            .doesNotContainAnyElementsOf(ACCEPTED_STATUSES);
    }

    @Test
    void 다른_주문에서_결제한_imp_uid로는_이_주문을_확정할_수_없다() {
        OrderFixture paidOrder = createNormalOrder(30_000);
        OrderFixture targetOrder = createNormalOrder(30_000);   // 같은 금액의 다른 주문
        String impUid = unique("imp");
        fakePaymentGateway.registerPaid(impUid, paidOrder.merchantUid(), paidOrder.amount());

        // PG 결제의 merchant_uid와 다른 값을 보내 다른 주문에 붙이려는 요청
        requestVerify(targetOrder, impUid, unique("mid-of-target-order"));

        Integer acceptedForTarget = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM payment_history WHERE order_id = ? AND status IN ('PROCESSING', 'COMPLETED', 'paid', 'PAID')",
            Integer.class, targetOrder.orderId());
        assertThat(acceptedForTarget).as("다른 주문의 결제로 인정된 결제 기록 수").isZero();
    }

    @Test
    void 다른_사용자의_주문은_결제를_확정할_수_없다() {
        OrderFixture order = createNormalOrder(30_000);
        String impUid = unique("imp");
        fakePaymentGateway.registerPaid(impUid, order.merchantUid(), order.amount());
        String otherUserToken = createUserAndGetToken();

        Map<?, ?> response = requestVerify(otherUserToken, order, impUid, order.merchantUid());

        assertThat(response.get("success")).as("다른 사용자의 확정 요청 결과").isEqualTo(false);
        assertThat(paymentStatuses(impUid)).as("다른 사용자가 확정을 시도한 결제 기록").isEmpty();
    }
}
