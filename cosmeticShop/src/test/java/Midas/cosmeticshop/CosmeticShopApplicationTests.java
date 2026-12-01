package Midas.cosmeticshop;

import Midas.cosmeticshop.payment.PaymentGatewayClient;
import Midas.cosmeticshop.support.FakePaymentGatewayClient;
import Midas.cosmeticshop.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class CosmeticShopApplicationTests extends IntegrationTestSupport {

	@Autowired
	PaymentGatewayClient paymentGatewayClient;

	@Test
	void contextLoads() {
		// 서비스가 주입받는 PG 클라이언트가 테스트용 가짜 구현으로 교체됐는지 확인
		assertThat(paymentGatewayClient).isInstanceOf(FakePaymentGatewayClient.class);
	}

	@Test
	void 랜덤_포트_서버에_HTTP로_요청할_수_있다() {
		ResponseEntity<String> response = restTemplate.getForEntity("/api/products/batch/latest", String.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
	}
}
