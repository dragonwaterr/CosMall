# 01. CosMall 결제 흐름 현황 (개선 전)

> 00의 "기본 흐름"과 비교하면서 읽는다. 동작 기준은 `main` @ `c84cc84`(2026-12-01)이다. 행 번호는 PG 조회 분리 리팩터링(03) 적용 후 기준이며, 동작은 같다.
> 아래 "문제점"은 코드를 읽고 판단한 것이며 **아직 테스트로 재현하지 않았다**. 재현 결과는 이후 문서에서 다룬다.

## 1. 실제 흐름 (카드 결제 기준)

```mermaid
sequenceDiagram
  participant B as 브라우저 (Order.jsx / CardPaymentForToss.jsx)
  participant S as CosMall 서버
  participant P as 포트원

  Note over B: 장바구니 합계 + 배송비 2500 - 할인 10% 를 FE가 계산
  B->>S: ① POST /api/orders { orderItemDTO[price..], totalPrice }
  S->>S: totalPrice(요청 값)로 Order 저장
  S-->>B: { orderId }
  B->>P: ② IMP.request_pay({ amount: FE 계산 금액 })
  P-->>B: rsp { success, imp_uid, merchant_uid }
  B->>S: ③ POST /api/payments { impUid, amount, paymentStatus:'PENDING' }
  S->>S: 요청 값 그대로 PaymentHistory 저장
  B->>S: ④ POST /api/payments/card { impUid, amount }
  S->>P: imp_uid로 결제 조회
  S->>S: PG 금액 == 요청 amount ? → status = 'PROCESSING'
  B->>S: ⑤ POST /api/payments/{id}/complete { status:'COMPLETED' }
  S->>S: status = 요청 값
```

계좌이체(`BankTransferPayment.jsx`, `/bank-transfer`)와 간편결제(`EasyPayment.jsx`, `/kakao-pay`)도 PG 이름과 엔드포인트만 다르고 흐름은 같다.

`POST /api/payments/verify`(`PaymentService.confirmPayment`)도 있다. 이 API는 PG 조회 결과로 금액·상태를 저장하는 가장 올바른 형태에 가깝지만, **FE에서 호출하지 않는다**.

## 2. 단계별로 무엇을 믿고 있나

| 단계 | 코드 | 서버가 믿는 클라이언트 값 |
|---|---|---|
| ① 주문 생성 | `OrderService.createSingleOrder` | `totalPrice`(그대로 저장, 81행), 상품별 `price`(할인율만 서버가 곱함, 61행) |
| ② 결제창 | `CardPaymentForToss.jsx` 36행 | `amount` — FE가 계산한 값으로 결제창을 연다 |
| ③ 결제 기록 생성 | `PaymentService.createPayment` | `amount`, `paymentStatus` 모두 요청 값 |
| ④ 결제 검증 | `PaymentService.verifyPayment` 122행 | PG 금액을 **요청의 `amount`**와 비교 |
| ⑤ 결제 완료 | `PaymentService.completePayment` 90행 | `status`를 요청 body 값으로 덮어씀 |

## 3. 00의 원칙에 비춰 본 문제점

1. **주문 금액의 기준이 클라이언트 값이다.** 배송비·할인 규칙이 FE에만 있고, 서버는 받은 `totalPrice`를 저장한다. 요청을 조작하면 1원짜리 주문도 만들 수 있다(추정).
2. **금액 검증의 비교 대상이 클라이언트 값이다.** ④는 "PG 금액 == 요청 amount"를 본다. 1,000원만 결제하고 `amount: 1000`을 보내면 통과한다(추정). 비교해야 할 것은 ①에서 서버가 저장한 주문 금액이다.
3. **결제 상태를 클라이언트가 정한다.** ⑤는 body의 `status`를 그대로 저장한다. 결제하지 않은 건도 `COMPLETED`로 바꿀 수 있다(추정).
4. **주문에 결제 상태가 없다.** `Order` 엔티티에 상태 필드가 없고, 결제와는 `PaymentHistory.orderId`(FK 아님, Long 값)로만 이어진다. 결제창에서 실패하거나 취소해도 ①의 주문은 그대로 남는다. 남은 주문이 결제된 것인지 아닌지 구분할 방법이 없다.
5. **PG 결제 상태와 주문 번호를 확인하지 않는다.** `verifyPayment`는 금액만 비교한다. PG 상태가 `ready`(미결제)·`failed`·`cancelled`여도 금액이 맞으면 `PROCESSING`으로 넘어간다. PG 결제의 `merchant_uid`가 이 주문의 것인지도 보지 않는다. 그래서 다른 주문에서 결제한 `imp_uid`를 가져와 붙일 수 있다(추정).
6. **결제 API에 소유자 확인이 없다.** `SecurityConfig`는 `/api/payments/**`에 대해 "USER 또는 COMPANY 로그인 여부"만 본다. 그래서 로그인한 아무 사용자나 남의 `paymentId`로 `/complete`를 호출해 상태를 바꿀 수 있다. `GET /api/payments/{orderId}`로 남의 결제 정보(구매자 이름·이메일)를 볼 수도 있다(추정).
7. **FE 콜백 처리가 공식 가이드와 다르다.** 성공 여부를 `rsp.success`로 판단한다(공식 예제는 `error_code` 유무). 그리고 `m_redirect_url`을 지정하지 않는다. 그래서 리다이렉트 방식으로 결제창이 뜨는 환경에서는 서버에 결제 결과가 전달되지 않는다(00 참고).
8. **같은 결제 확정 요청이 겹칠 때의 동작이 정의되어 있지 않다.** `PaymentHistory.impUid`에는 `@Column(unique = true)`가 있다. 그래서 같은 `imp_uid` 행이 두 개 생기지는 않을 것으로 보인다. 다만 동시 요청이 왔을 때 무엇을 응답하는지, 상태가 꼬이지 않는지는 확인이 필요하다(가설).

이번 개선 범위는 1~5와 8이다. 6(소유자 확인)과 7(FE 콜백·리다이렉트)은 남은 과제로 기록한다. 단, 결제 확정 API를 새로 정리할 때 "주문의 주인만 확정할 수 있다"는 조건은 함께 넣을지 검토한다.

## 4. 개선 전에 미리 알아둘 연관 영향

- **매출 통계**(`PaymentHistoryRepository`의 주간 매출·Top5 쿼리)는 `status = 'paid'`인 행만 센다. 그런데 현재 FE 흐름은 최종 상태를 `'COMPLETED'`로 저장한다. 즉 **지금 흐름으로 결제한 건은 통계에 잡히지 않는다**(정적 분석, 미확인). 결제 상태 값을 바꾸면 통계 결과가 달라지므로, 변경할 때 함께 기록한다.
- 응답 형식: 결제 API는 실패해도 HTTP 200에 `{ success:false, error }`로 응답한다. FE는 이 형식에 맞춰져 있다.
