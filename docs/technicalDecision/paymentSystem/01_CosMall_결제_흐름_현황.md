# 01. CosMall 결제 흐름 현황(개선 전)

> 00의 기본 흐름과 비교하며 읽는다. 동작 기준은 `main` @ `c84cc84`(2026-12-01)이고, 행 번호는 PG 조회 분리 리팩터링(03) 적용 후 기준이다. 리팩터링으로 동작은 바뀌지 않았다.
> 3절의 문제점은 코드를 읽고 판단한 것이며 아직 테스트로 재현하지 않았다. 재현 결과는 이후 문서에 기록한다.

## 1. 카드 결제 흐름

```mermaid
sequenceDiagram
  participant B as 브라우저 (Order.jsx / CardPaymentForToss.jsx)
  participant S as CosMall 서버
  participant P as 포트원

  Note over B: 장바구니 합계 + 배송비 2500 - 할인 10%를 FE가 계산
  B->>S: ① POST /api/orders { orderItemDTO[price..], totalPrice }
  S->>S: 요청의 totalPrice로 Order 저장
  S-->>B: { orderId }
  B->>P: ② IMP.request_pay({ amount: FE 계산 금액 })
  P-->>B: rsp { success, imp_uid, merchant_uid }
  B->>S: ③ POST /api/payments { impUid, amount, paymentStatus:'PENDING' }
  S->>S: 요청 값 그대로 PaymentHistory 저장
  B->>S: ④ POST /api/payments/card { impUid, amount }
  S->>P: imp_uid로 결제 조회
  S->>S: PG 금액과 요청 amount가 같으면 status = 'PROCESSING'
  B->>S: ⑤ POST /api/payments/{id}/complete { status:'COMPLETED' }
  S->>S: status = 요청 값
```

계좌이체(`BankTransferPayment.jsx`, `/bank-transfer`)와 간편결제(`EasyPayment.jsx`, `/kakao-pay`)는 PG 이름과 엔드포인트만 다르고 흐름은 같다.

`POST /api/payments/verify`(`PaymentService.confirmPayment`)는 PG 조회 결과로 금액과 상태를 저장한다. 네 결제 API 중 서버 검증 원칙에 가장 가깝지만 FE에서 호출하지 않는다.

## 2. 단계별로 서버가 그대로 쓰는 클라이언트 값

| 단계 | 코드 | 클라이언트 값 |
|---|---|---|
| ① 주문 생성 | `OrderService.createSingleOrder` | `totalPrice`를 그대로 저장(81행). 상품별 `price`도 요청 값에 서버가 할인율만 곱함(61행) |
| ② 결제창 | `CardPaymentForToss.jsx` 36행 | FE가 계산한 `amount`로 결제창을 연다 |
| ③ 결제 기록 생성 | `PaymentService.createPayment` | `amount`, `paymentStatus` 모두 요청 값 |
| ④ 결제 검증 | `PaymentService.verifyPayment` 122행 | PG 금액을 요청의 `amount`와 비교 |
| ⑤ 결제 완료 | `PaymentService.completePayment` 90행 | 요청 body의 `status`로 덮어씀 |

## 3. 00의 원칙에 비춰 본 문제점

1. 주문 금액의 기준이 클라이언트 값이다. 배송비와 할인 규칙이 FE에만 있고 서버는 받은 `totalPrice`를 저장한다. 요청을 조작하면 1원짜리 주문도 만들 수 있다(추정).
2. 금액 검증에서 클라이언트 값과 비교한다. ④는 PG 금액과 요청의 `amount`를 비교하므로, 1,000원만 결제하고 `amount: 1000`을 보내면 통과한다(추정). 비교 대상은 ①에서 서버가 저장한 주문 금액이어야 한다.
3. 결제 상태를 클라이언트가 정한다. ⑤는 body의 `status`를 그대로 저장하므로 결제하지 않은 건도 `COMPLETED`로 바꿀 수 있다(추정).
4. 주문에 결제 상태가 없다. `Order` 엔티티에는 상태 필드가 없고, 결제와는 `PaymentHistory.orderId`(외래 키가 아닌 Long 값)로만 이어진다. 결제창에서 실패하거나 취소해도 ①의 주문이 남고, 남은 주문이 결제됐는지 구분할 수 없다.
5. PG 결제 상태와 주문 번호를 확인하지 않는다. `verifyPayment`는 금액만 비교한다. PG 상태가 `ready`(미결제)·`failed`·`cancelled`여도 금액이 맞으면 `PROCESSING`으로 넘어간다. PG 결제의 `merchant_uid`가 이 주문의 것인지도 확인하지 않아서, 다른 주문에서 결제한 `imp_uid`를 붙일 수 있다(추정).
6. 결제 API에 소유자 확인이 없다. `SecurityConfig`는 `/api/payments/**`에 USER 또는 COMPANY로 로그인했는지만 확인한다. 로그인한 사용자라면 남의 `paymentId`로 `/complete`를 호출해 상태를 바꿀 수 있고, `GET /api/payments/{orderId}`로 남의 결제 정보(구매자 이름·이메일)를 볼 수 있다(추정).
7. FE 콜백 처리가 공식 가이드와 다르다. 성공 여부를 `rsp.success`로 판단하고(공식 예제는 `error_code` 유무), `m_redirect_url`을 지정하지 않는다. 리다이렉트 방식으로 결제창이 뜨는 환경에서는 결제 결과가 서버에 전달되지 않는다(00 참고).
8. 같은 결제 확정 요청이 동시에 들어올 때의 동작이 정해져 있지 않다. `PaymentHistory.impUid`에 `@Column(unique = true)`가 있어 같은 `imp_uid` 행이 두 개 생기지는 않을 것으로 보인다. 동시 요청에 각각 무엇을 응답하는지, 상태가 꼬이지 않는지는 확인해야 한다(가설).

이번 개선 범위는 1~5와 8이다. 6과 7은 남은 과제로 기록한다. 단, 결제 확정 API를 정리할 때 주문한 사용자만 확정할 수 있다는 조건을 함께 넣을지 검토한다.

## 4. 개선 전에 알아둘 연관 영향

- 매출 통계(`PaymentHistoryRepository`의 주간 매출·Top5 쿼리)는 `status = 'paid'`인 행만 센다. 현재 FE 흐름은 최종 상태를 `'COMPLETED'`로 저장하므로 지금 흐름으로 결제한 건은 통계에 잡히지 않는다(정적 분석, 미확인). 결제 상태 값을 바꾸면 통계 결과가 달라지므로 변경할 때 함께 기록한다.
- 결제 API는 실패해도 HTTP 200에 `{ success:false, error }`로 응답하고, FE는 이 형식에 맞춰져 있다.
