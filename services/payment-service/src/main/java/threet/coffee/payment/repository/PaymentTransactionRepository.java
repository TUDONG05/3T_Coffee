package threet.coffee.payment.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import threet.coffee.payment.entity.PaymentTransaction;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {
    Optional<PaymentTransaction> findByTransactionCode(String transactionCode);

    Optional<PaymentTransaction> findByPayosOrderCode(Long payosOrderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentTransaction p WHERE p.payosOrderCode = :payosOrderCode")
    Optional<PaymentTransaction> findByPayosOrderCodeForUpdate(@Param("payosOrderCode") Long payosOrderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentTransaction p WHERE p.id = :id")
    Optional<PaymentTransaction> findByIdForUpdate(@Param("id") Long id);

    Optional<PaymentTransaction> findTopByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

    Optional<PaymentTransaction> findTopByOrderCodeOrderByCreatedAtDescIdDesc(String orderCode);

    List<PaymentTransaction> findByUserIdOrderByCreatedAtDesc(Long userId);
}
