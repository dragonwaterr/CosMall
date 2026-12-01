package Midas.cosmeticshop.payment;

import java.math.BigDecimal;

/**
 * PG 서버가 응답한 결제 정보 중 서버 검증에 쓰는 값.
 *
 * @param status PG 결제 상태 문자열 (Iamport 기준 ready / paid / cancelled / failed)
 */
public record PgPayment(String impUid, String merchantUid, BigDecimal amount, String status) {
}
