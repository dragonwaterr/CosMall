package Midas.cosmeticshop.controller;

import Midas.cosmeticshop.dto.BaseUserDetails;
import Midas.cosmeticshop.dto.payment.*;
import Midas.cosmeticshop.entity.PaymentHistory;
import Midas.cosmeticshop.service.PaymentService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /*
     * 결제 확정. 결제창 콜백에서 받은 imp_uid와 주문 id만 받는다.
     * 금액·상태는 서버가 PG 조회 결과로 판단하므로 요청 값을 쓰지 않는다. 결제 수단별 경로는 기록할 결제 수단만 다르다.
     */
    @PostMapping("/card")
    public ResponseEntity<Map<String, Object>> processCardPayment(
        @AuthenticationPrincipal BaseUserDetails user, @RequestBody PaymentProcessRequest request) {
        return confirm(user, request.getOrderId(), request.getImpUid(), "CARD");
    }

    @PostMapping("/bank-transfer")
    public ResponseEntity<Map<String, Object>> processBankTransfer(
        @AuthenticationPrincipal BaseUserDetails user, @RequestBody PaymentProcessRequest request) {
        return confirm(user, request.getOrderId(), request.getImpUid(), "BANK_TRANSFER");
    }

    @PostMapping("/kakao-pay")
    public ResponseEntity<Map<String, Object>> processKakaoPay(
        @AuthenticationPrincipal BaseUserDetails user, @RequestBody PaymentProcessRequest request) {
        return confirm(user, request.getOrderId(), request.getImpUid(), "KAKAO_PAY");
    }

    @PostMapping("/verify")
    public ResponseEntity<Map<String, Object>> verifyPayment(
        @AuthenticationPrincipal BaseUserDetails user, @RequestBody Map<String, String> request) {
        Long orderId = request.containsKey("order_id") ? Long.valueOf(request.get("order_id")) : null;
        return confirm(user, orderId, request.get("imp_uid"), request.getOrDefault("pay_method", "card"));
    }

    // 실패도 HTTP 200 + success:false 로 응답한다 (기존 FE 응답 처리 방식 유지)
    private ResponseEntity<Map<String, Object>> confirm(BaseUserDetails user, Long orderId, String impUid, String payMethod) {
        Map<String, Object> response = new HashMap<>();
        try {
            PaymentHistory payment = paymentService.confirmPayment(user.getUsername(), orderId, impUid, payMethod);
            response.put("success", true);
            response.put("paymentId", payment.getId());
            response.put("orderId", payment.getOrderId());
            response.put("status", payment.getStatus());
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
        }
        return ResponseEntity.ok(response);
    }

    // 주문별 결제 정보 조회
    @GetMapping("/order/{orderId}")
    public ResponseEntity<PaymentHistory> getPaymentByOrderId(@PathVariable Long orderId) {
        PaymentHistory payment = paymentService.getPaymentByOrderId(orderId)
                .orElseThrow(() -> new RuntimeException("결제 정보를 찾을 수 없습니다."));
        return ResponseEntity.ok(payment);
    }

    // 결제 상태 조회
    @GetMapping("/{orderId}")
    public ResponseEntity<PaymentResponseDTO> getPaymentStatus(@PathVariable Long orderId) {
        PaymentHistory payment = paymentService.getPaymentByOrderId(orderId)
            .orElseThrow(() -> new RuntimeException("결제 정보를 찾을 수 없습니다."));
        
        PaymentResponseDTO response = PaymentResponseDTO.builder()
            .paymentId(payment.getId())
            .orderId(payment.getOrderId())
            .amount(payment.getAmount())
            .paymentMethod(payment.getPaymentMethod())
            .status(payment.getStatus())
            .buyerName(payment.getBuyerName())
            .buyerEmail(payment.getBuyerEmail())
            .build();
            
        return ResponseEntity.ok(response);
    }

    /* 특정기업 최근 1주일간 판매 금액 통계 반환 */
    @GetMapping("/statistics/weekly/{companyName}")
    public ResponseEntity<Map<String, Integer>> getWeeklySalesStatistics(
        @PathVariable String companyName) {
        Map<String, Integer> statistics = paymentService.getWeeklySalesStatistics(companyName);
        return ResponseEntity.ok(statistics);
    }

    /* 특정 기업 가장 많이 팔린 제품 top 5 정보 반환 */
    @GetMapping("/statistics/top-products/{companyName}")
    public ResponseEntity<List<TopProductDTO>> getTop5Products(
        @PathVariable String companyName) {
        List<TopProductDTO> topProducts = paymentService.getTop5ProductsByCompany(companyName);
        return ResponseEntity.ok(topProducts);
    }

    /* 특정 기업의 최신순 payment 트랜잭션 기록 반환 */
    @GetMapping("/transactions/{companyName}")
    public ResponseEntity<List<TransactionDTO>> getLatestTransactions(
        @PathVariable String companyName,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "5") int size) {
        List<TransactionDTO> transactions = paymentService.getLatestTransactionsByCompany(
            companyName, page, size);
        return ResponseEntity.ok(transactions);
    }
}