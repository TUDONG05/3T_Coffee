package threet.coffee.identity.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import threet.coffee.identity.entity.User;

@Service
public class JwtService {

    private static final String ROLES_CLAIM = "roles";

    private final java.security.KeyPair keyPair;
    private final long accessTtlMinutes;

    public JwtService(java.security.KeyPair keyPair,
                      @Value("${identity.jwt.access-ttl-minutes:15}") long accessTtlMinutes) {
        this.keyPair = keyPair;
        this.accessTtlMinutes = accessTtlMinutes;
    }

    public long accessTtlSeconds() {
        return accessTtlMinutes * 60;
    }

    public String issueAccessToken(User user) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(accessTtlSeconds());
        return Jwts.builder()
                .id(java.util.UUID.randomUUID().toString())
                .subject(String.valueOf(user.getId()))
                .claim(ROLES_CLAIM, List.of(user.getRole().name()))
                .claim("accessVersion", user.getAccessVersion())
                .claim("email", user.getEmail())
                .claim("name", user.getFullName() != null && !user.getFullName().isBlank() ? user.getFullName() : user.getEmail())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();
    }

    public java.security.PublicKey getPublicKey() {
        return keyPair.getPublic();
    }

    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(keyPair.getPublic())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
