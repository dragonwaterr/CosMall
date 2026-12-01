package Midas.cosmeticshop.payment;

/**
 * 외부 PG(결제대행사) 결제 조회 경계.
 * 서비스는 PG SDK 대신 이 인터페이스에 의존하고, 테스트에서는 가짜 구현으로 교체한다.
 */
public interface PaymentGatewayClient {

    /**
     * PG 서버에 저장된 결제 정보를 imp_uid로 조회한다.
     *
     * @throws PaymentGatewayException 조회 실패(존재하지 않는 결제, 통신 오류 등)
     */
    PgPayment getPayment(String impUid);
}
