package threet.coffee.payment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PaymentApplicationTests {

    @LocalServerPort
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

    private String createTestToken(Long userId, String email, String role) {
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                String.format("{\"sub\":\"%d\",\"userId\":%d,\"name\":\"Test User\",\"email\":\"%s\",\"roles\":[\"%s\"]}",
                        userId, userId, email, role).getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".";
    }

    @Test
    void healthIsPublicForContainerProbes() throws Exception {
        var response = get("/actuator/health");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void readinessIncludesDatabase() throws Exception {
        assertThat(get("/actuator/health/readiness").statusCode()).isEqualTo(200);
    }

    @Test
    void initiatePaymentTransactionAndConfirm() throws Exception {
        String token = createTestToken(101L, "user@test.com", "ROLE_CUSTOMER");

        // 1. Initiate VietQR payment
        String initiateBody = """
                {
                    "orderId": 1001,
                    "orderCode": "ORD-20261110-001",
                    "userId": 101,
                    "amount": 75000,
                    "paymentMethod": "VIETQR"
                }
                """;

        var initReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/initiate"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(initiateBody))
                .build();

        var initResp = client.send(initReq, HttpResponse.BodyHandlers.ofString());
        assertThat(initResp.statusCode()).isEqualTo(201);
        assertThat(initResp.body()).contains("ORD-20261110-001");
        assertThat(initResp.body()).contains("vietqr.io");
        assertThat(initResp.body()).contains("PENDING");

        // Extract transactionCode
        String body = initResp.body();
        int idx = body.indexOf("\"transactionCode\":\"");
        assertThat(idx).isGreaterThan(-1);
        String txCode = body.substring(idx + 19, body.indexOf("\"", idx + 19));

        // 2. Query transaction with token
        var getReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/transaction/" + txCode))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
        var getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString());
        assertThat(getResp.statusCode()).isEqualTo(200);
        assertThat(getResp.body()).contains(txCode);

        // 3. Unauthorized access check without token
        var noAuthReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/transaction/" + txCode))
                .GET()
                .build();
        assertThat(client.send(noAuthReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);

        // 4. Confirm mock payment
        var confirmReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/" + txCode + "/confirm-mock"))
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        var confirmResp = client.send(confirmReq, HttpResponse.BodyHandlers.ofString());
        assertThat(confirmResp.statusCode()).isEqualTo(200);
        assertThat(confirmResp.body()).contains("\"success\":true");
        assertThat(confirmResp.body()).contains("SUCCESS");
    }

    @Test
    void managementDetailsAreNotPublic() throws Exception {
        assertThat(get("/actuator/env").statusCode()).isIn(401, 403);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
