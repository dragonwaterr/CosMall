package Midas.cosmeticshop.payment;

import Midas.cosmeticshop.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.SoftAssertions.assertSoftly;

/**
 * 주문 금액은 서버가 상품 가격·할인율·배송비로 계산해야 한다. 요청 본문의 단가와 총액은 쓰지 않는다.
 */
class OrderAmountTamperingTest extends IntegrationTestSupport {

    @Test
    void 요청의_단가와_총액을_조작해도_주문_금액은_서버가_상품_가격으로_계산한다() {
        String token = createUserAndGetToken();
        Long productId = createProduct(10_000, 10);   // 할인가 9,000원

        // 정상 요청이라면 단가 10,000, 총액 18,700(18,000 + 배송비 2,500 - 프로모션 10%)을 보낸다
        Long orderId = createOrder(token, productId, 2, 1, 1);

        Integer totalPrice = jdbcTemplate.queryForObject(
            "SELECT total_price FROM orders WHERE id = ?", Integer.class, orderId);
        Integer unitPrice = jdbcTemplate.queryForObject(
            "SELECT price FROM order_items WHERE order_id = ?", Integer.class, orderId);

        assertSoftly(softly -> {
            softly.assertThat(unitPrice).as("주문 상품 단가(할인 적용)").isEqualTo(9_000);
            softly.assertThat(totalPrice).as("주문 총액").isEqualTo(PaymentTestPrices.orderTotal(9_000, 2));
        });
    }
}
