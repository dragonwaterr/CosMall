package Midas.cosmeticshop.payment;

import Midas.cosmeticshop.repository.PaymentHistoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.SoftAssertions.assertSoftly;

/**
 * 기업별 매출은 주문 상품 단가 × 수량으로 집계한다.
 * 결제 금액(배송비·프로모션이 반영된 주문 전체 금액)에 수량을 곱하면 매출이 부풀려진다.
 */
class SalesStatisticsTest extends PaymentScenarioSupport {

    @Autowired
    private PaymentHistoryRepository paymentHistoryRepository;

    @Test
    void 결제가_확정된_주문의_매출은_상품_단가와_수량으로_집계한다() {
        String token = createUserAndGetToken();
        Long productId = createProduct(10_000, 0);
        String companyName = jdbcTemplate.queryForObject(
            "SELECT c.company_name FROM products p JOIN companies c ON p.company_id = c.id WHERE p.id = ?",
            String.class, productId);

        // 10,000원 × 2개: 결제 금액은 20,500원(배송비 2,500, 프로모션 -2,000), 상품 매출은 20,000원
        int amount = PaymentTestPrices.orderTotal(10_000, 2);
        Map<?, ?> created = createOrderResponse(token, productId, 2, 10_000, amount);
        OrderFixture order = new OrderFixture(token, ((Number) created.get("orderId")).longValue(),
            amount, created.get("merchantUid").toString());
        String impUid = unique("imp");
        fakePaymentGateway.registerPaid(impUid, order.merchantUid(), order.amount());
        requestVerify(order, impUid, order.merchantUid());

        List<Object[]> top5 = paymentHistoryRepository.findTop5ProductsByCompany(companyName);
        List<Object[]> weekly = paymentHistoryRepository.findWeeklySalesByCompany(
            companyName, LocalDateTime.now().minusDays(7));

        assertSoftly(softly -> {
            softly.assertThat(top5).as("상위 상품 행 수").hasSize(1);
            softly.assertThat(((Number) top5.get(0)[4]).longValue()).as("상위 상품 매출").isEqualTo(20_000L);
            softly.assertThat(weekly).as("주간 매출 행 수").hasSize(1);
            softly.assertThat(((Number) weekly.get(0)[1]).longValue()).as("주간 매출").isEqualTo(20_000L);
        });
    }
}
