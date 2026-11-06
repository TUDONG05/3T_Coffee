package threet.coffee.identity.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import threet.coffee.identity.entity.PendingPasswordReset;

public interface PendingPasswordResetRepository extends JpaRepository<PendingPasswordReset, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PendingPasswordReset p where p.email = :email")
    Optional<PendingPasswordReset> lockByEmail(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PendingPasswordReset p where p.resetId = :id")
    Optional<PendingPasswordReset> lockByResetId(@Param("id") String id);

    Optional<PendingPasswordReset> findByResetId(String resetId);
}
