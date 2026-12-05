package Midas.cosmeticshop.repository;

import Midas.cosmeticshop.dto.DailyOrderStatsBatchDTO;
import Midas.cosmeticshop.entity.Order;
import Midas.cosmeticshop.entity.OrderStatus;
import Midas.cosmeticshop.entity.user.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    @Query("""
        SELECT new Midas.cosmeticshop.dto.DailyOrderStatsBatchDTO(
            (SELECT SUM(o.totalPrice) FROM Order o WHERE o.createdAt BETWEEN :start AND :end),
            (SELECT COUNT(o) FROM Order o WHERE o.createdAt BETWEEN :start AND :end),
            (SELECT SUM(oi.quantity) FROM OrderItem oi WHERE oi.order.createdAt BETWEEN :start AND :end)
        )
    """)
    DailyOrderStatsBatchDTO findOrderStatsBetween(LocalDateTime start, LocalDateTime end);

    Optional<List<Order>> findAllByUser(User user);

    /* 현재 상태가 from 일 때만 to 로 바꾼다. 바뀐 행 수(0 또는 1)를 반환한다 */
    @Modifying
    @Query("UPDATE Order o SET o.status = :to WHERE o.id = :id AND o.status = :from")
    int updateStatus(@Param("id") Long id, @Param("from") OrderStatus from, @Param("to") OrderStatus to);
}
