package threet.coffee.order.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import threet.coffee.order.entity.Order;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findByOrderCode(String orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);

    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);

    /** Ids of the user's completed (delivered) orders containing the product, oldest first. */
    @Query("""
        SELECT DISTINCT o.id FROM Order o JOIN o.items i
        WHERE o.userId = :userId AND i.productId = :productId AND o.status = 'COMPLETED'
        ORDER BY o.id
        """)
    List<Long> completedOrderIds(@Param("userId") Long userId, @Param("productId") Long productId);

    Page<Order> findByUserId(Long userId, Pageable pageable);

    @Query("""
        SELECT o FROM Order o WHERE o.userId = :userId
          AND (:status IS NULL OR o.status = :status)
          AND (:search IS NULL OR LOWER(o.orderCode) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '!')
        """)
    Page<Order> searchHistory(@Param("userId") Long userId, @Param("status") String status,
                             @Param("search") String search, Pageable pageable);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.items WHERE o.id IN :ids")
    List<Order> fetchItemsForOrders(@Param("ids") List<Long> ids);

    @Query("SELECT o FROM Order o WHERE " +
           "(:status IS NULL OR o.status = :status) AND " +
           "(:search IS NULL OR LOWER(o.orderCode) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(o.customerName) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(o.customerPhone) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<Order> searchAdmin(@Param("status") String status, @Param("search") String search, Pageable pageable);

    /**
     * Revenue is the total of orders that are paid and not cancelled; this is the single definition the admin
     * dashboard and the admin assistant must agree on. The range is [from, to).
     */
    @Query("""
        SELECT COALESCE(SUM(CASE WHEN o.paymentStatus = 'PAID' AND o.status <> 'CANCELLED' THEN o.totalAmount ELSE 0L END), 0L) AS revenue,
               COALESCE(SUM(CASE WHEN o.paymentStatus = 'PAID' AND o.status <> 'CANCELLED' THEN 1L ELSE 0L END), 0L) AS paidOrders,
               COUNT(o) AS totalOrders
        FROM Order o WHERE o.createdAt >= :from AND o.createdAt < :to
        """)
    RevenueTotals revenueBetween(@Param("from") Instant from, @Param("to") Instant to);

    interface RevenueTotals {
        long getRevenue();
        long getPaidOrders();
        long getTotalOrders();
    }
}
