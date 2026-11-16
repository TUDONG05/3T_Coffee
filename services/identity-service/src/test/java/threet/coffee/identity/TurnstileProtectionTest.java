package threet.coffee.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "identity.turnstile.enabled=true", "identity.turnstile.site-key=public-site",
        "identity.turnstile.secret-key=private-secret"})
@ActiveProfiles("test")
class TurnstileProtectionTest {
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> post(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void publicConfigurationExposesOnlyPublicKeyAndIsNotCached() throws Exception {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/auth/turnstile/config")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"enabled\":true", "\"siteKey\":\"public-site\"")
                .doesNotContain("private-secret", "secretKey");
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    }

    @Test
    void allInteractiveAuthRoutesRejectBeforeBodyValidation() throws Exception {
        for (String path : new String[] {"login", "register", "register/verify", "register/resend", "forgot-password", "reset-password", "google"}) {
            HttpResponse<String> response = post("/api/auth/" + path);
            assertThat(response.statusCode()).as(path).isEqualTo(400);
            assertThat(response.body()).contains("Turnstile verification failed");
        }
    }

    @Test
    void sessionMaintenanceAndGoogleChallengeDoNotRequireTurnstile() throws Exception {
        for (String path : new String[] {"refresh", "logout", "google/challenge"}) {
            assertThat(post("/api/auth/" + path).body()).as(path)
                    .doesNotContain("Turnstile verification failed");
        }
    }
}
