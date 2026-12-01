package Midas.cosmeticshop.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.MySQLContainer;

import java.io.IOException;
import java.nio.file.Files;

/**
 * 실제 MySQL(Testcontainers) + 내장 서버(랜덤 포트) 위에서 HTTP로 호출하는 통합 테스트의 베이스 클래스.
 * .env 없이 돌도록 application.yml의 환경 변수 값을 여기서 모두 채우고, PG는 {@link FakePaymentGatewayClient}로 교체한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(FakePaymentGatewayConfig.class)
@TestPropertySource(properties = {
    "spring.jpa.hibernate.ddl-auto=create",
    "spring.jpa.properties.hibernate.show-sql=false",
    // 아래 값은 @ServiceConnection이 실제 접속 정보로 대체한다. 자리표시 값은 플레이스홀더 해석용
    "spring.datasource.url=jdbc:mysql://placeholder/test",
    "spring.datasource.username=test",
    "spring.datasource.password=test",
    "spring.jwt.secretKey=test-jwt-secret-key-at-least-32-bytes-long!!",
    "iamport.api.key=test",
    "iamport.api.secret=test",
    "decorator.datasource.p6spy.enable-logging=false"
})
public abstract class IntegrationTestSupport {

    // 테스트 클래스 간 컨테이너 하나를 공유한다 (Spring 컨텍스트 캐시와 수명을 맞춤)
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    static {
        MYSQL.start();
    }

    @DynamicPropertySource
    static void uploadDir(DynamicPropertyRegistry registry) throws IOException {
        String dir = Files.createTempDirectory("cosmall-test-images").toAbsolutePath().toString();
        registry.add("file.upload-dir", () -> dir);
    }

    @Autowired
    protected TestRestTemplate restTemplate;

    @Autowired
    protected FakePaymentGatewayClient fakePaymentGateway;
}
