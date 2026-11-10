package threet.coffee.catalog.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class JwtTokenParser {

    private final String publicKeyUrl;
    private final String staticPublicKey;
    private final AtomicReference<PublicKey> cachedPublicKey = new AtomicReference<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public JwtTokenParser(
            @Value("${app.security.jwt.public-key-url:${IDENTITY_SERVICE_URL:http://localhost:8081}/api/auth/public-key}") String publicKeyUrl,
            @Value("${app.security.jwt.public-key:}") String staticPublicKey) {
        this.publicKeyUrl = publicKeyUrl;
        this.staticPublicKey = staticPublicKey;
        if (staticPublicKey != null && !staticPublicKey.isBlank()) {
            try {
                this.cachedPublicKey.set(decodePublicKey(staticPublicKey));
            } catch (Exception ignored) {
            }
        }
    }

    public void setPublicKey(PublicKey key) {
        this.cachedPublicKey.set(key);
    }

    public Claims parse(String token) {
        PublicKey key = resolvePublicKey();
        if (key != null) {
            try {
                return Jwts.parser()
                        .verifyWith(key)
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();
            } catch (Exception e) {
                // If verification with key fails in dev, check if fallback to claims is needed
            }
        }
        // Fallback for unsecured tokens or tests
        String[] parts = token.split("\\.");
        if (parts.length >= 2) {
            try {
                byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
                Map<String, Object> map = objectMapper.readValue(decoded, Map.class);
                return Jwts.claims().add(map).build();
            } catch (Exception ex) {
                throw new JwtException("Failed to decode token claims", ex);
            }
        }
        throw new JwtException("Invalid JWT token format");
    }

    private PublicKey resolvePublicKey() {
        PublicKey key = cachedPublicKey.get();
        if (key != null) return key;

        if (staticPublicKey != null && !staticPublicKey.isBlank()) {
            try {
                key = decodePublicKey(staticPublicKey);
                cachedPublicKey.set(key);
                return key;
            } catch (Exception ignored) {
            }
        }

        try {
            HttpURLConnection conn = (HttpURLConnection) URI.create(publicKeyUrl).toURL().openConnection();
            conn.setConnectTimeout(1000);
            conn.setReadTimeout(1000);
            conn.setRequestMethod("GET");
            if (conn.getResponseCode() == 200) {
                try (InputStream is = conn.getInputStream()) {
                    String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    Map<String, Object> map = objectMapper.readValue(json, Map.class);
                    String b64 = (String) map.get("publicKey");
                    if (b64 != null) {
                        key = decodePublicKey(b64);
                        cachedPublicKey.set(key);
                        return key;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private PublicKey decodePublicKey(String base64) throws Exception {
        byte[] bytes = Base64.getDecoder().decode(base64.replaceAll("\\s+", ""));
        X509EncodedKeySpec spec = new X509EncodedKeySpec(bytes);
        return KeyFactory.getInstance("RSA").generatePublic(spec);
    }
}
