# CosMall

화장품 쇼핑몰. 회원·기업 회원 가입, 상품 등록과 조회, 장바구니, 주문, 포트원(아임포트 V1) 결제, 기업별 매출 통계를 제공한다.

- 원본 저장소: [Online-Cosmetic/cosmeticShop](https://github.com/Online-Cosmetic/cosmeticShop)
- 개발 기간: 2025.04 ~ 2025.06
- 개선 작업 기간: 2026.12 ~ (이 저장소)

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| 백엔드 | Java 17, Spring Boot 3.4.4, Spring Data JPA, Spring Security(JWT) |
| DB | MySQL 8 |
| 결제 | 포트원 V1(`iamport-rest-client-java`) |
| 프론트엔드 | React, Vite |
| 테스트 | JUnit 5, Testcontainers(MySQL 8.4), `@SpringBootTest(RANDOM_PORT)` |

## 개선 기록 (2026.12 ~)

| 날짜 | 내용 | PR |
|---|---|---|
| 2026-12-01 | 로컬 실행 설정을 환경 변수(`.env`) 기반으로 복구하고 업로드 이미지 경로를 설정으로 분리 | [#1](https://github.com/dragonwaterr/CosMall/pull/1) |
| 2026-12-02 | PG 조회를 인터페이스로 분리하고, 실제 MySQL과 HTTP 요청으로 결제 흐름을 검증하는 통합 테스트 환경 구성 | [#2](https://github.com/dragonwaterr/CosMall/pull/2) |
| 2026-12-02 | 주문 금액과 결제 확정을 서버가 판단하도록 수정: 요청 금액 조작, PG 금액 불일치, 미결제·다른 주문 결제의 확정을 차단하고, 같은 확정 요청이 동시에 와도 같은 성공 결과를 반환 (동시 확정 10×10: 실패 응답 89/100 → 0/100) | [#3](https://github.com/dragonwaterr/CosMall/pull/3) |

결정 과정과 근거는 [`docs/technicalDecision/paymentSystem`](docs/technicalDecision/paymentSystem/README.md)에 정리했다.

## 실행

```bash
cd cosmeticShop
cp .env.example .env        # DB 접속 정보, JWT 키, 포트원 키 등을 채운다
./gradlew bootRun           # 포트 9000
```

- JDK 17이 필요하다.
- 테스트(`./gradlew test`)는 Testcontainers로 MySQL 컨테이너를 띄우므로 Docker가 필요하다. `.env` 없이 실행된다.
