package Midas.cosmeticshop.payment;

/**
 * 테스트에서 기대하는 주문 금액 계산. 현재 FE(Order.jsx)가 화면에 보여주는 규칙과 같다.
 * 상품 합계 + 배송비 2,500원(합계가 0보다 클 때) - 상품 합계의 10%(원 단위 버림)
 */
final class PaymentTestPrices {

    private PaymentTestPrices() {
    }

    static int orderTotal(int discountedUnitPrice, int quantity) {
        int itemsTotal = discountedUnitPrice * quantity;
        int shippingFee = itemsTotal > 0 ? 2_500 : 0;
        int promotion = itemsTotal / 10;
        return itemsTotal + shippingFee - promotion;
    }
}
