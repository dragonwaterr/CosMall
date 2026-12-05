package Midas.cosmeticshop.support;

import Midas.cosmeticshop.entity.GenderType;
import Midas.cosmeticshop.entity.product.Product;
import Midas.cosmeticshop.entity.product.ThumbnailImage;
import Midas.cosmeticshop.entity.user.Company;
import Midas.cosmeticshop.entity.user.User;
import Midas.cosmeticshop.entity.user.UserRole;
import Midas.cosmeticshop.jwt.JWTUtil;
import Midas.cosmeticshop.repository.ProductRepository;
import Midas.cosmeticshop.repository.ThumbnailImageRepository;
import Midas.cosmeticshop.repository.user.CompanyRepository;
import Midas.cosmeticshop.repository.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.MySQLContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 실제 MySQL(Testcontainers) + 내장 서버(랜덤 포트) 위에서 HTTP로 호출하는 통합 테스트의 베이스 클래스.
 * .env 없이 돌도록 application.yml의 환경 변수 값을 여기서 모두 채우고, PG는 {@link FakePaymentGatewayClient}로 교체한다.
 * 컨텍스트와 DB는 모든 테스트가 공유한다(스키마 생성은 컨텍스트 기동 시 한 번). 각 테스트는 고유한 데이터(imp_uid 등)를 만들어 쓴다.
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
    // 로컬 .env의 메일 계정이 테스트에 섞여 실제 메일이 나가지 않게 막는다
    "spring.mail.host=localhost",
    "spring.mail.username=",
    "spring.mail.password=",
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

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ThumbnailImageRepository thumbnailImageRepository;

    @Autowired
    private JWTUtil jwtUtil;

    private static final AtomicLong SEQUENCE = new AtomicLong();

    @BeforeEach
    void resetFakePaymentGateway() {
        fakePaymentGateway.reset();
    }

    /* 테스트끼리 DB를 공유하므로 UNIQUE 컬럼 값은 매번 새로 만든다 */
    protected static String unique(String prefix) {
        return prefix + "_" + System.nanoTime() + "_" + SEQUENCE.incrementAndGet();
    }

    /* 일반 회원을 저장하고 액세스 토큰을 반환한다 */
    protected String createUserAndGetToken() {
        String userId = unique("user");
        userRepository.save(User.builder()
            .userId(userId)
            .password("unused")
            .role(UserRole.USER)
            .createdAt(LocalDateTime.now())
            .username("구매자")
            .age(20)
            .genderType(GenderType.NONE)
            .nickName(userId)
            .emailAddress(userId + "@test.com")
            .build());
        return jwtUtil.createJwt("access", userId, UserRole.USER.name(), 600_000L);
    }

    /* 판매 기업과 상품(썸네일 포함, 실제 상품 등록과 같은 형태)을 저장하고 상품 id를 반환한다 */
    protected Long createProduct(int price, int discountRate) {
        String companyUserId = unique("company");
        Company company = companyRepository.save(Company.builder()
            .userId(companyUserId)
            .password("unused")
            .role(UserRole.COMPANY)
            .createdAt(LocalDateTime.now())
            .companyName(unique("brand"))
            .emailAddress(companyUserId + "@test.com")
            .approved(true)
            .build());
        Product product = productRepository.save(Product.builder()
            .company(company)
            .categoryId(1)
            .productName(unique("product"))
            .price(price)
            .stock(100)
            .discountRate(discountRate)
            .createdAt(LocalDateTime.now())
            .build());
        thumbnailImageRepository.save(ThumbnailImage.builder()
            .product(product)
            .imageUrl("/images/test.jpg")
            .build());
        return product.getId();
    }

    /* 현재 FE(Order.jsx)와 같은 형태로 주문을 생성하고 주문 id를 반환한다. 단가와 총액은 호출한 쪽이 정한다 */
    protected Long createOrder(String token, Long productId, int quantity, int unitPrice, int totalPrice) {
        return ((Number) createOrderResponse(token, productId, quantity, unitPrice, totalPrice).get("orderId")).longValue();
    }

    /* 주문 생성 응답 본문. 개선 후에는 서버가 계산한 amount와 발급한 merchantUid가 함께 온다 */
    @SuppressWarnings("rawtypes")
    protected Map createOrderResponse(String token, Long productId, int quantity, int unitPrice, int totalPrice) {
        Map<String, Object> request = Map.of(
            "orderItemDTO", List.of(Map.of(
                "productId", productId,
                "productName", "상품",
                "quantity", quantity,
                "price", unitPrice)),
            "addressDTO", Map.of("city", "서울", "street", "테헤란로 1", "detail", "101호"),
            "totalPrice", totalPrice);
        return postJson("/api/orders", token, request).getBody();
    }

    @SuppressWarnings("rawtypes")
    protected ResponseEntity<Map> postJson(String url, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return restTemplate.exchange(url, HttpMethod.POST, new HttpEntity<>(body, headers), Map.class);
    }
}
