package Midas.cosmeticshop.entity;

/* 주문의 결제 진행 상태. 결제 확정은 PENDING_PAYMENT → PAID 한 방향으로만 바뀐다 */
public enum OrderStatus {
    PENDING_PAYMENT,
    PAID
}
