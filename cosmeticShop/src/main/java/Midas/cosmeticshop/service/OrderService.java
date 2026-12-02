package Midas.cosmeticshop.service;

import Midas.cosmeticshop.dto.BaseUserDetails;
import Midas.cosmeticshop.dto.order.DeliveryStatusDTO;
import Midas.cosmeticshop.dto.order.OrderDTO;
import Midas.cosmeticshop.dto.order.OrderItemDTO;
import Midas.cosmeticshop.dto.AddressDTO;
import Midas.cosmeticshop.dto.order.PurchasedOrderItemResponse;
import Midas.cosmeticshop.entity.DeliveryStatus;
import Midas.cosmeticshop.entity.Order;
import Midas.cosmeticshop.entity.OrderAddress;
import Midas.cosmeticshop.entity.OrderItem;
import Midas.cosmeticshop.entity.product.Product;
import Midas.cosmeticshop.entity.user.Company;
import Midas.cosmeticshop.entity.user.User;
import Midas.cosmeticshop.repository.OrderItemRepository;
import Midas.cosmeticshop.repository.OrderRepository;
import Midas.cosmeticshop.repository.ProductRepository;
import Midas.cosmeticshop.repository.user.CompanyRepository;
import Midas.cosmeticshop.repository.user.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final OrderItemRepository orderItemRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;

    private static final int SHIPPING_FEE = 2_500;
    private static final int PROMOTION_PERCENT = 10;
    private static final int MAX_QUANTITY = 999;

    /* 주문 금액은 상품 가격·할인율·배송비·프로모션으로 서버가 계산한다. 요청의 단가와 총액은 쓰지 않는다 */
    @Transactional
    public Order createSingleOrder(List<OrderItemDTO> orderItemDTOs, AddressDTO addressDTO) {
        // 사용자 조회
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        BaseUserDetails baseUserDetails = (BaseUserDetails) auth.getPrincipal();
        User user = userRepository.findByUserId(baseUserDetails.getUsername())
            .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));

        if (orderItemDTOs == null || orderItemDTOs.isEmpty()) {
            throw new IllegalArgumentException("주문 상품이 없습니다.");
        }

        // 주문 생성
        Order order = new Order();
        List<OrderItemDTO> calculatedOrderItems = new ArrayList<>();
        int itemsTotal = 0;

        // 각 주문 아이템 처리
        for (OrderItemDTO orderItemDTO : orderItemDTOs) {
            // 음수 수량을 섞으면 다른 상품 금액을 깎을 수 있다
            Integer quantity = orderItemDTO.getQuantity();
            if (quantity == null || quantity < 1 || quantity > MAX_QUANTITY) {
                throw new IllegalArgumentException("주문 수량이 올바르지 않습니다: " + quantity);
            }
            Product product = productRepository.findById(orderItemDTO.getProductId())
                .orElseThrow(() -> new RuntimeException("상품을 찾을 수 없습니다: " + orderItemDTO.getProductId()));

            int discountRate = product.getDiscountRate();
            int discountedPrice = product.getPrice() * (100 - discountRate) / 100;
            itemsTotal = Math.addExact(itemsTotal, Math.multiplyExact(discountedPrice, quantity));

            OrderItemDTO calculatedOrderItemDTO = OrderItemDTO.builder()
                .productId(product.getId())
                .productName(product.getProductName())
                .quantity(orderItemDTO.getQuantity())
                .price(discountedPrice)
                .deliveryStatus("READY")
                .build();

            calculatedOrderItems.add(calculatedOrderItemDTO);

            OrderItem orderItem = OrderItem.fromDTO(calculatedOrderItemDTO, order, product);
            orderItem.setOrder(order);
            orderItem.setProduct(product);
            order.getOrderItems().add(orderItem);
        }

        int shippingFee = itemsTotal > 0 ? SHIPPING_FEE : 0;
        int promotion = itemsTotal * PROMOTION_PERCENT / 100;

        // OrderDTO 생성
        OrderDTO orderDTO = OrderDTO.builder()
            .totalPrice(itemsTotal + shippingFee - promotion)
            .city(addressDTO.getCity())
            .street(addressDTO.getStreet())
            .detail(addressDTO.getDetail())
            .orderItems(calculatedOrderItems)
            .build();

        order = order.makeOrder(user, orderDTO);
        user.getOrders().add(order);

        return orderRepository.save(order);
    }

    @Transactional
    public void createOrders(List<OrderItemDTO> orderItemDTOList, AddressDTO addressDTO) {
        createSingleOrder(orderItemDTOList, addressDTO);
    }

    @Transactional(readOnly = true)
    public OrderDTO getSingleOrderDetail(BaseUserDetails baseUserDetails, Long orderId) {
        Order order = orderRepository.findById(orderId).orElseThrow(
            () -> new RuntimeException("주문 정보가 없습니다 !!!")
        );

        if(!order.getUser().getUserId().equals(baseUserDetails.getUsername())) {
            throw new RuntimeException("주문한 사용자 정보가 다릅니다 !!!");
        }

        List<OrderItem> orderItems = orderItemRepository.findAllByOrderId(orderId);
        OrderAddress orderAddress = order.getOrderAddress();

        List<OrderItemDTO> orderItemDTOs = new ArrayList<>();
        for (OrderItem item : orderItems) {
            orderItemDTOs.add(item.toDTO());
        }

        return OrderDTO.builder()
            .totalPrice(order.getTotalPrice())
            .city(orderAddress.getCity())
            .street(orderAddress.getStreet())
            .detail(orderAddress.getDetail())
            .orderItems(orderItemDTOs)
            .build();
    }

    @Transactional(readOnly = true)
    public List<OrderDTO> getMyOrders(BaseUserDetails baseUserDetails) {
        User user = userRepository.findByUserId(baseUserDetails.getUsername())
            .orElseThrow(() -> new RuntimeException("회원 정보를 불러오지 못했습니다 !!!"));

        List<Order> orderList = orderRepository.findAllByUser(user)
            .orElseThrow(() -> new RuntimeException("주문 정보가 없습니다 !!!"));

        return orderList.stream()
            .map(Order::toDTO)
            .collect(Collectors.toList());
    }


    @Transactional(readOnly = true)
    public List<PurchasedOrderItemResponse> getMyOrderItemsByDeliveryStatus(BaseUserDetails baseUserDetails, String deliveryStatus) {
        User user = userRepository.findByUserId(baseUserDetails.getUsername())
            .orElseThrow(() -> new RuntimeException("회원 정보를 불러오지 못했습니다 !!!"));

        DeliveryStatus status = deliveryStatus.equals("COMP") ? DeliveryStatus.COMP
            : deliveryStatus.equals("READY") ? DeliveryStatus.READY : DeliveryStatus.PROG;

        List<Order> allByUser = orderRepository.findAllByUser(user)
            .orElseThrow(() -> new RuntimeException("주문 정보가 없습니다 !!!"));

        List<PurchasedOrderItemResponse> purchasedOrderItemResponses = new ArrayList<>();
        for(Order order : allByUser) {
            Long orderId = order.getId();
            for(OrderItem item : order.getOrderItems()) {
                if(item.getDeliveryStatus().equals(status)) {
                    purchasedOrderItemResponses
                        .add(new PurchasedOrderItemResponse(item.toDTO(), orderId));
                }
            }
        }

        return purchasedOrderItemResponses;
    }

    /* 단일 상품주문 삭제 */
    @Transactional
    public void cancelOrderItem(Long orderItemId, BaseUserDetails baseUserDetails) {
        OrderItem item = orderItemRepository.findById(orderItemId)
            .orElseThrow(() -> new RuntimeException("상품주문 정보가 없습니다 !!!"));

        Order order = item.getOrder();
        if (!order.getUser().getUserId().equals(baseUserDetails.getUsername())) {
            throw new RuntimeException("주문한 사용자 정보가 다릅니다 !!!");
        }

        if (item.getDeliveryStatus() != DeliveryStatus.READY) {
            throw new RuntimeException("이미 배송이 시작된 상품입니다");
        }

        order.removeOrderItem(item);
        orderItemRepository.delete(item);
    }

    /* 여러개 상품주문 삭제 */
    @Transactional
    public void cancelOrderItems(List<Long> orderItemIds, BaseUserDetails baseUserDetails) {
        List<OrderItem> items = orderItemRepository.findAllById(orderItemIds);

        for(OrderItem item : items) {
            Order order = item.getOrder();
            if (!order.getUser().getUserId().equals(baseUserDetails.getUsername())) {
                throw new RuntimeException("주문한 사용자 정보가 다릅니다 !!!");
            }
            if (item.getDeliveryStatus() != DeliveryStatus.READY) {
                throw new RuntimeException("이미 배송이 시작된 상품입니다");
            }

            order.removeOrderItem(item);
            orderItemRepository.delete(item);
        }
    }

    @Transactional
    public void cancelOrder(Long orderId, BaseUserDetails baseUserDetails) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new RuntimeException("주문 정보가 없습니다 !!!"));

        if (!order.getUser().getUserId().equals(baseUserDetails.getUsername())) {
            throw new RuntimeException("주문한 사용자 정보가 다릅니다 !!!");
        }

        List<OrderItem> orderItems = orderItemRepository.findAllByOrderId(orderId);
        for (OrderItem item : orderItems) {
            if (item.getDeliveryStatus() != DeliveryStatus.READY) {
                throw new RuntimeException("이미 배송이 시작된 상품입니다");
            }
        }

        orderItemRepository.deleteAll(orderItems);
        orderRepository.delete(order);
    }

    @Transactional
    public void cancelOrders(List<Long> orderIdList, BaseUserDetails baseUserDetails) {
        for (Long orderId : orderIdList) {
            cancelOrder(orderId, baseUserDetails);
        }
    }

    /* 해당 기업의 상품을 주문상품 내역을 모두 반환 */
    @Transactional(readOnly = true)
    public ResponseEntity<List<PurchasedOrderItemResponse>> getAllOrderItemsByCompany(String companyName) {
        List<OrderItem> orderItems = orderItemRepository.findAllByCompanyName(companyName);
        List<OrderItemDTO> orderItemDTOs = orderItems.stream()
            .map(OrderItem::toDTO)
            .toList();

        Long orderId = orderItems.get(0).getOrder().getId();
        List<PurchasedOrderItemResponse> purchasedOrderItemResponses = new ArrayList<>();
        for(OrderItemDTO dto : orderItemDTOs) {
            purchasedOrderItemResponses
                .add(new PurchasedOrderItemResponse(dto, orderId));
        }

        return ResponseEntity.ok(purchasedOrderItemResponses);
    }

    /* 기업의 주문상품 배송상태 변경 메소드 */
    @Transactional
    public ResponseEntity<Void> changeItemDeliveryStatus(
        BaseUserDetails baseUserDetails, @Valid DeliveryStatusDTO deliveryStatusDTO) {

        Company company = companyRepository.findByUserId(baseUserDetails.getUsername());
        if(company == null) {
            return ResponseEntity.badRequest().build();
        }

        Long orderItemId = deliveryStatusDTO.getOrderItemId();
        DeliveryStatus deliveryStatus = DeliveryStatus.valueOf(deliveryStatusDTO.getDeliveryStatus());

        return orderItemRepository.updateDeliveryStatus(orderItemId, deliveryStatus);
    }

    @Transactional
    public ResponseEntity<String> changeItemDeliveryStatus(Long orderItemId, String deliveryStatus) {
        DeliveryStatus status = DeliveryStatus.valueOf(deliveryStatus);
        try {
            orderItemRepository.updateDeliveryStatus(orderItemId, status);
            return ResponseEntity.ok("배송 상태가 성공적으로 변경되었습니다.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("배송 상태 변경에 실패했습니다.");
        }
    }
}