package Midas.cosmeticshop.service;

import Midas.cosmeticshop.dto.payment.*;
import Midas.cosmeticshop.entity.Order;
import Midas.cosmeticshop.entity.OrderStatus;
import Midas.cosmeticshop.entity.PaymentHistory;
import Midas.cosmeticshop.entity.user.User;
import Midas.cosmeticshop.payment.PaymentConfirmException;
import Midas.cosmeticshop.payment.PaymentGatewayClient;
import Midas.cosmeticshop.payment.PgPayment;
import Midas.cosmeticshop.repository.OrderRepository;
import Midas.cosmeticshop.repository.PaymentHistoryRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class PaymentService {

    /* PG(포트원) 결제 완료 상태. 결제 기록에도 이 값을 저장하며 매출 통계 쿼리가 이 값으로 집계한다 */
    static final String PG_STATUS_PAID = "paid";

    private final PaymentGatewayClient paymentGatewayClient;
    private final PaymentHistoryRepository paymentHistoryRepository;
    private final OrderRepository orderRepository;
    private final TransactionTemplate transactionTemplate;

    public PaymentService(PaymentGatewayClient paymentGatewayClient,
                          PaymentHistoryRepository paymentHistoryRepository,
                          OrderRepository orderRepository,
                          PlatformTransactionManager transactionManager) {
        this.paymentGatewayClient = paymentGatewayClient;
        this.paymentHistoryRepository = paymentHistoryRepository;
        this.orderRepository = orderRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 결제 확정. 클라이언트가 보낸 금액·상태는 쓰지 않고 PG 조회 결과로만 판단한다.
     * PG 상태가 paid이고, 금액이 서버에 저장된 주문 금액과 같고, merchant_uid가 주문의 것이어야 한다.
     * 같은 imp_uid로 다시 요청하면 처음 확정한 결과를 그대로 반환한다.
     */
    public PaymentHistory confirmPayment(String userId, Long orderId, String impUid, String payMethod) {
        try {
            return transactionTemplate.execute(status -> confirmInTransaction(userId, orderId, impUid, payMethod));
        } catch (DataIntegrityViolationException e) {
            // 같은 imp_uid를 동시에 확정한 다른 요청이 먼저 커밋했다(imp_uid UNIQUE). 그 결과를 반환한다
            return transactionTemplate.execute(status -> {
                Order order = findOwnedOrder(userId, orderId);
                return findConfirmed(order, impUid).orElseThrow(() -> e);
            });
        }
    }

    private PaymentHistory confirmInTransaction(String userId, Long orderId, String impUid, String payMethod) {
        Order order = findOwnedOrder(userId, orderId);

        Optional<PaymentHistory> confirmed = findConfirmed(order, impUid);
        if (confirmed.isPresent()) {
            return confirmed.get();
        }

        PgPayment pgPayment = paymentGatewayClient.getPayment(impUid);
        if (!PG_STATUS_PAID.equals(pgPayment.status())) {
            throw new PaymentConfirmException("PG 결제가 완료되지 않았습니다: " + pgPayment.status());
        }
        if (order.getMerchantUid() == null || !order.getMerchantUid().equals(pgPayment.merchantUid())) {
            throw new PaymentConfirmException("결제의 주문 번호가 주문과 다릅니다.");
        }
        if (pgPayment.amount().compareTo(BigDecimal.valueOf(order.getTotalPrice())) != 0) {
            throw new PaymentConfirmException("결제 금액이 주문 금액과 다릅니다.");
        }

        PaymentHistory payment = new PaymentHistory();
        payment.setImpUid(impUid);
        payment.setMerchantUid(pgPayment.merchantUid());
        payment.setOrderId(order.getId());
        payment.setAmount(order.getTotalPrice());
        payment.setPaymentMethod(payMethod);
        payment.setStatus(PG_STATUS_PAID);
        User buyer = order.getUser();
        payment.setBuyerName(buyer.getUsername());
        payment.setBuyerEmail(buyer.getEmailAddress());
        // imp_uid UNIQUE: 같은 결제를 동시에 확정하면 한 요청만 INSERT에 성공한다
        paymentHistoryRepository.save(payment);

        // 결제 대기 상태일 때만 결제 완료로 바꾼다. 다른 결제로 이미 완료된 주문이면 이 확정은 롤백한다
        if (orderRepository.updateStatus(order.getId(), OrderStatus.PENDING_PAYMENT, OrderStatus.PAID) == 0) {
            throw new PaymentConfirmException("이미 결제가 완료된 주문입니다.");
        }
        return payment;
    }

    private Order findOwnedOrder(String userId, Long orderId) {
        if (orderId == null) {
            throw new PaymentConfirmException("주문 정보가 없습니다.");
        }
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new PaymentConfirmException("주문을 찾을 수 없습니다."));
        if (!order.getUser().getUserId().equals(userId)) {
            throw new PaymentConfirmException("주문한 사용자만 결제를 확정할 수 있습니다.");
        }
        return order;
    }

    private Optional<PaymentHistory> findConfirmed(Order order, String impUid) {
        return paymentHistoryRepository.findByImpUid(impUid)
            .filter(payment -> order.getId().equals(payment.getOrderId()))
            .filter(payment -> PG_STATUS_PAID.equals(payment.getStatus()));
    }

    public Optional<PaymentHistory> getPaymentByOrderId(Long orderId) {
        return paymentHistoryRepository.findByOrderId(orderId);
    }


    /* 지난 1주일간 특정 기업 제품의 세일즈 금액 통계 반환 */
    @Transactional(readOnly = true)
    public Map<String, Integer> getWeeklySalesStatistics(String companyName) {
        LocalDateTime startDate = LocalDateTime.now().minusDays(7);
        List<Object[]> results = paymentHistoryRepository.findWeeklySalesByCompany(companyName, startDate);

        Map<String, Integer> dailySales = new HashMap<>();

        // 최근 7일간의 날짜를 모두 포함하도록 초기화
        for (int i = 0; i < 7; i++) {
            String date = LocalDateTime.now().minusDays(i).toLocalDate().toString();
            dailySales.put(date, 0);
        }

        // 실제 판매 데이터로 업데이트
        for (Object[] result : results) {
            String date = ((Date) result[0]).toLocalDate().toString();
            Integer total = ((Number) result[1]).intValue();
            dailySales.put(date, total);
        }

        return dailySales;
    }

    /* 특정 기업 가장 많이 팔린 제품 top 5 정보 반환 */
    @Transactional(readOnly = true)
    public List<TopProductDTO> getTop5ProductsByCompany(String companyName) {
        List<Object[]> results = paymentHistoryRepository.findTop5ProductsByCompany(companyName);

        return results.stream().map(result ->
            TopProductDTO.builder()
                .productId(((Number) result[0]).longValue())
                .productName((String) result[1])
                .price(((Number) result[2]).intValue())
                .totalQuantity(((Number) result[3]).intValue())
                .totalSales(((Number) result[4]).longValue())
                .build()
        ).collect(Collectors.toList());
    }

    /* 특정 기업의 최신순 payment 트랜잭션 기록 반환 */
    @Transactional(readOnly = true)
    public List<TransactionDTO> getLatestTransactionsByCompany(String companyName, int page, int size) {
        int offset = page * size;
        List<Object[]> results = paymentHistoryRepository.findLatestTransactionsByCompany(
            companyName, size, offset);

        return results.stream().map(result ->
            TransactionDTO.builder()
                .id(((Number) result[0]).longValue())
                .impUid((String) result[1])
                .merchantUid((String) result[2])
                .amount(((Number) result[3]).intValue())
                .paymentMethod((String) result[4])
                .status((String) result[5])
                .buyerName((String) result[6])
                .buyerEmail((String) result[7])
                .createdAt(((Timestamp) result[8]).toLocalDateTime())
                .orderId(((Number) result[9]).longValue())
                .build()
        ).collect(Collectors.toList());
    }

}
