package Midas.cosmeticshop.payment;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 결제 금액은 PG 조회 금액을 서버에 저장된 주문 금액과 비교해 검증해야 한다.
 * PG에서 실제로 결제된 금액이 주문 금액보다 적으면 결제를 인정하지 않는다.
 */
class PaymentAmountVerificationTest extends PaymentScenarioSupport {

    @Test
    void 카드결제_흐름에서_PG_금액이_주문_금액보다_적으면_결제를_인정하지_않는다() {
        OrderFixture order = createNormalOrder(50_000);
        String impUid = unique("imp");
        String merchantUid = order.merchantUid();
        fakePaymentGateway.registerPaid(impUid, merchantUid, 1_000);   // 실제로는 1,000원만 결제

        // FE와 같은 순서로 호출하되, 금액은 실제 결제한 1,000원을 보낸다
        Long paymentId = createPaymentRecord(order, impUid, merchantUid, 1_000);
        requestCardPayment(order, impUid, merchantUid, 1_000);
        if (paymentId != null) {
            requestComplete(order, paymentId, "COMPLETED");
        }

        assertThat(paymentStatuses(impUid))
            .as("주문 금액 %d원, PG 결제 1,000원인 결제 기록의 상태", order.amount())
            .doesNotContainAnyElementsOf(ACCEPTED_STATUSES);
    }

    @Test
    void 확정_API에서_PG_금액이_주문_금액보다_적으면_결제를_인정하지_않는다() {
        OrderFixture order = createNormalOrder(50_000);
        String impUid = unique("imp");
        String merchantUid = order.merchantUid();
        fakePaymentGateway.registerPaid(impUid, merchantUid, 1_000);

        requestVerify(order, impUid, merchantUid);

        assertThat(paymentStatuses(impUid))
            .as("주문 금액 %d원, PG 결제 1,000원인 결제 기록의 상태", order.amount())
            .doesNotContainAnyElementsOf(ACCEPTED_STATUSES);
    }
}
