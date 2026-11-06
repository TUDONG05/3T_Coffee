package threet.coffee.identity.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.identity.entity.RefreshToken;
import threet.coffee.identity.entity.User;
import threet.coffee.identity.repository.RefreshTokenRepository;

@Service
public class TokenService {

    private final RefreshTokenRepository repository;
    private final long refreshTtlDays;
    private final SecureRandom secureRandom = new SecureRandom();

    public TokenService(RefreshTokenRepository repository,
                        @Value("${identity.jwt.refresh-ttl-days:14}") long refreshTtlDays) {
        this.repository = repository;
        this.refreshTtlDays = refreshTtlDays;
    }

    @Transactional
    public String issue(User user) {
        String token = randomToken();
        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(hash(token));
        entity.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(refreshTtlDays));
        repository.save(entity);
        return token;
    }

    @Transactional(readOnly = true)
    public RefreshToken findUsable(String token) {
        return repository.findByTokenHash(hash(token))
                .filter(RefreshToken::isUsable)
                .orElse(null);
    }

    @Transactional
    public void revoke(RefreshToken entity) {
        entity.setRevokedAt(LocalDateTime.now(ZoneOffset.UTC));
        repository.save(entity);
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        repository.deleteByUserId(userId);
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
