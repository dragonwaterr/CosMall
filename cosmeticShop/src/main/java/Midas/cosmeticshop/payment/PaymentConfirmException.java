package Midas.cosmeticshop.payment;

/* 결제 확정 조건(주문 소유자, PG 상태·금액·주문 번호)을 만족하지 않을 때 */
public class PaymentConfirmException extends RuntimeException {

    public PaymentConfirmException(String message) {
        super(message);
    }
}
