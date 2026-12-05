package Midas.cosmeticshop.dto.payment;

import lombok.Getter;
import lombok.Setter;

/* 결제 확정 요청. 금액·상태는 서버가 PG 조회로 판단하므로 받지 않는다 */
@Getter @Setter
public class PaymentProcessRequest {
    private String impUid;           // 아임포트 결제 고유 ID
    private Long orderId;            // 주문 ID
}
