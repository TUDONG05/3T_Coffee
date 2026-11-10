package threet.coffee.payment.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import threet.coffee.payment.entity.PaymentTransaction;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {
    Optional<PaymentTransaction> findByTransactionCode(String transactionCode);

    Optional<PaymentTransaction> findTopByOrderIdOrderByCreatedAtDesc(Long orderId);

    Optional<PaymentTransaction> findTopByOrderCodeOrderByCreatedAtDesc(String orderCode);

    List<PaymentTransaction> findByUserIdOrderByCreatedAtDesc(Long userId);
}
