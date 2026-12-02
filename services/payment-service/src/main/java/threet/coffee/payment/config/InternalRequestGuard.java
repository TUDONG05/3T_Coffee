package threet.coffee.payment.config;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class InternalRequestGuard {

    public static final String SECRET_HEADER = "X-Internal-Secret";
    private static final String CF_HEADER = "Cf-Connecting-Ip";

    private final String internalSecret;
    private final Environment environment;

    public InternalRequestGuard(
            @Value("${app.internal.webhook-secret:}") String internalSecret,
            Environment environment) {
        this.internalSecret = internalSecret == null ? "" : internalSecret.trim();
        this.environment = environment;
    }

    @PostConstruct
    void validateConfig() {
        boolean isTest = Arrays.asList(environment.getActiveProfiles()).contains("test");
        if (!isTest && (internalSecret.isBlank()
                || "dev-internal-secret".equals(internalSecret)
                || "local-internal-secret-replace-me".equals(internalSecret))) {
            throw new IllegalStateException("INTERNAL_WEBHOOK_SECRET must be set to a non-default value outside test profile");
        }
    }

    public String getInternalSecret() {
        return internalSecret;
    }

    public void requireInternal(HttpServletRequest request) {
        if (request.getHeader(CF_HEADER) != null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "External tunnel access to internal endpoints is denied");
        }
        String provided = request.getHeader(SECRET_HEADER);
        if (internalSecret.isBlank() || provided == null || provided.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Missing internal secret");
        }
        if (!MessageDigest.isEqual(
                internalSecret.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal secret");
        }
    }
}
