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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "identity.google.client-id=")
@ActiveProfiles("test")
class GoogleAuthDisabledTest {
    @LocalServerPort
    int port;

    @Test
    void missingClientIdIsReportedWithoutBreakingPasswordLogin() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpResponse<String> config = client.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/auth/google/config")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(config.statusCode()).isEqualTo(200);
        assertThat(config.body()).contains("\"enabled\":false");
        assertThat(config.body()).doesNotContain("secret");
        HttpResponse<String> challenge = client.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/api/auth/google/challenge"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(challenge.statusCode()).isEqualTo(503);
    }
}
