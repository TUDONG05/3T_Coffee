package threet.coffee.payment.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.SignatureException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class JwtTokenParser {

    private final String publicKeyUrl;
    private final boolean staticKey;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile PublicKey key;
    private volatile long fetchedAt;
    private volatile long lastForcedAt;

    public JwtTokenParser(
            @Value("${app.security.jwt.public-key-url:${IDENTITY_SERVICE_URL:http://localhost:8081}/api/auth/public-key}") String publicKeyUrl,
            @Value("${app.security.jwt.public-key:}") String publicKey) {
        this.publicKeyUrl = publicKeyUrl;
        this.staticKey = publicKey != null && !publicKey.isBlank();
        if (staticKey) {
            this.key = decode(publicKey);
        }
    }

    public Claims parse(String token) {
        PublicKey verificationKey = resolve(false);
        try {
            return verify(token, verificationKey);
        } catch (SignatureException ex) {
            // Identity rotates its signing key on restart. Refresh once, with a rate limit.
            if (!staticKey) {
                try {
                    return verify(token, resolve(true));
                } catch (JwtException | IllegalArgumentException invalid) {
                    return null;
                }
            }
            return null;
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }

    private Claims verify(String token, PublicKey verificationKey) {
        Claims claims = Jwts.parser().verifyWith(verificationKey).build().parseSignedClaims(token).getPayload();
        if (claims.getExpiration() == null || Long.parseLong(claims.getSubject()) <= 0) {
            return null;
        }
        return claims;
    }

    private synchronized PublicKey resolve(boolean force) {
        if (key != null && (staticKey || (!force && System.currentTimeMillis() - fetchedAt < 60000))) {
            return key;
        }
        if (force && key != null) {
            long now = System.currentTimeMillis();
            if (now - lastForcedAt < 2000) {
                return key;
            }
            lastForcedAt = now;
        }
        try {
            var request = HttpRequest.newBuilder(URI.create(publicKeyUrl)).timeout(Duration.ofSeconds(3)).GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Identity key unavailable");
            }
            key = decode(objectMapper.readTree(response.body()).path("publicKey").asText());
            fetchedAt = System.currentTimeMillis();
            return key;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Identity verification temporarily unavailable");
        }
    }

    private PublicKey decode(String encoded) {
        try {
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid RSA public key", ex);
        }
    }
}
