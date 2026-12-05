package Midas.cosmeticshop.payment;

import Midas.cosmeticshop.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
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

    @Test
    void 음수_수량을_섞어_다른_상품_금액을_깎는_주문은_만들어지지_않는다() {
        String token = createUserAndGetToken();
        Long expensive = createProduct(30_000, 0);
        Long discounting = createProduct(29_000, 0);
        Integer before = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);

        var response = postJson("/api/orders", token, Map.of(
            "orderItemDTO", List.of(
                Map.of("productId", expensive, "quantity", 1),
                Map.of("productId", discounting, "quantity", -1)),
            "addressDTO", Map.of("city", "서울", "street", "테헤란로 1", "detail", "101호")));

        Integer after = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM orders", Integer.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).as("음수 수량 주문 응답 성공 여부").isFalse();
        assertThat(after).as("음수 수량 요청 후 주문 수").isEqualTo(before);
    }
}
