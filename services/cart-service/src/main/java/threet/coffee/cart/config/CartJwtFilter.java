package threet.coffee.cart.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class CartJwtFilter extends OncePerRequestFilter {
    private final String keyUrl;
    private volatile PublicKey key;
    private volatile long fetchedAt;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    public CartJwtFilter(@Value("${app.services.identity-url:http://localhost:8081}") String identity,
                         @Value("${app.security.jwt.public-key:}") String staticKey) {
        keyUrl = identity + "/api/auth/public-key";
        if (!staticKey.isBlank()) { key = decode(staticKey); fetchedAt = Long.MAX_VALUE; }
    }
    private PublicKey decode(String value) {
        try { return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(value))); }
        catch (Exception e) { throw new IllegalArgumentException("Invalid public key", e); }
    }
    private synchronized PublicKey resolve() throws Exception {
        if (key != null && (fetchedAt == Long.MAX_VALUE || System.currentTimeMillis() - fetchedAt < 60000)) return key;
        var response = http.send(HttpRequest.newBuilder(URI.create(keyUrl)).timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("Identity unavailable");
        key = decode(new ObjectMapper().readTree(response.body()).path("publicKey").asText());
        fetchedAt = System.currentTimeMillis();
        return key;
    }
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (request.getRequestURI().startsWith("/api/cart") && header != null && header.startsWith("Bearer ")) {
            PublicKey verificationKey;
            try {
                verificationKey = resolve();
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                // An unavailable identity dependency does not invalidate the user's session.
                response.setStatus(503);
                return;
            }
            try {
                var claims = Jwts.parser().verifyWith(verificationKey).build().parseSignedClaims(header.substring(7)).getPayload();
                long userId = Long.parseLong(claims.getSubject());
                if (userId <= 0 || claims.getExpiration() == null) throw new IllegalArgumentException("Invalid subject or expiration");
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(userId, null, List.of()));
            } catch (Exception ex) {
                SecurityContextHolder.clearContext();
                response.setStatus(401);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
