package threet.coffee.identity.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.JacksonException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.identity.exception.TurnstileVerificationException;

public class TurnstileVerifier {
    private static final URI SITEVERIFY = URI.create("https://challenges.cloudflare.com/turnstile/v0/siteverify");
    private final boolean enabled;
    private final String siteKey;
    private final String secretKey;
    private final Set<String> allowedHostnames;
    private final HttpClient client;
    private final JsonMapper json = JsonMapper.builder().build();

    public TurnstileVerifier(boolean enabled, String siteKey, String secretKey, String allowedHostnames) {
        this(enabled, siteKey, secretKey, allowedHostnames,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                        .followRedirects(HttpClient.Redirect.NEVER).build());
    }

    public TurnstileVerifier(boolean enabled, String siteKey, String secretKey, String allowedHostnames,
            HttpClient client) {
        this.enabled = enabled;
        this.siteKey = siteKey == null ? "" : siteKey.trim();
        this.secretKey = secretKey == null ? "" : secretKey.trim();
        this.allowedHostnames = Arrays.stream((allowedHostnames == null ? "" : allowedHostnames).split(","))
                .map(String::trim).filter(value -> !value.isEmpty())
                .map(value -> value.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
        this.client = client;
        if (enabled && (this.siteKey.isBlank() || this.secretKey.isBlank())) {
            throw new IllegalStateException("Turnstile enabled requires TURNSTILE_SITE_KEY and TURNSTILE_SECRET_KEY");
        }
    }

    public boolean isEnabled() { return enabled; }
    public String getSiteKey() { return enabled ? siteKey : ""; }

    public void verify(String token) {
        if (!enabled) return;
        if (token == null || token.isBlank() || token.length() > 2048) {
            throw rejected();
        }
        String body = "secret=" + encode(secretKey) + "&response=" + encode(token);
        HttpRequest request = HttpRequest.newBuilder(SITEVERIFY).timeout(Duration.ofSeconds(6))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw unavailable();
            JsonNode result = json.readTree(response.body());
            if (result == null || !result.path("success").isBoolean()) throw unavailable();
            if (!result.path("success").booleanValue()) throw rejected();
            String hostname = result.path("hostname").asString("").toLowerCase(Locale.ROOT);
            if (!allowedHostnames.isEmpty() && !allowedHostnames.contains(hostname)) throw rejected();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | JacksonException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static ResponseStatusException rejected() {
        return new TurnstileVerificationException(HttpStatus.BAD_REQUEST,
                "Xác minh chống bot không hợp lệ hoặc đã hết hạn. Vui lòng xác minh lại.");
    }

    private static ResponseStatusException unavailable() {
        return new TurnstileVerificationException(HttpStatus.SERVICE_UNAVAILABLE,
                "Chưa thể xác minh chống bot. Vui lòng thử lại sau.");
    }
}
