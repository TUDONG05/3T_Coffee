package threet.coffee.identity.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import threet.coffee.identity.entity.GoogleLoginChallenge;

public interface GoogleLoginChallengeRepository extends JpaRepository<GoogleLoginChallenge, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select challenge from GoogleLoginChallenge challenge where challenge.nonceHash = :hash")
    Optional<GoogleLoginChallenge> findForUpdate(@Param("hash") String hash);

    void deleteByExpiresAtBefore(LocalDateTime now);
}
