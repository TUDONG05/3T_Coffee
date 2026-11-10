package threet.coffee.order;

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
class OrderApplicationTests {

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
    void ordersRequireAuthentication() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/my"))
                .GET()
                .build();
        assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
    }

    @Test
    void createOrderLifecycleAndAdminStatusUpdate() throws Exception {
        String customerToken = createTestToken(201L, "customer@test.com", "ROLE_CUSTOMER");
        String adminToken = createTestToken(999L, "admin@test.com", "ROLE_ADMIN");

        // 1. Customer creates order with VietQR
        String orderBody = """
                {
                    "customerName": "Nguyen Van A",
                    "customerPhone": "0987654321",
                    "shippingAddress": "123 Pho Hue, Hai Ba Trung, Ha Noi",
                    "notes": "Giao giờ hành chính",
                    "paymentMethod": "VIETQR",
                    "items": [
                        {
                            "productId": 1,
                            "productName": "Cà phê sữa đá",
                            "productImage": "https://example.com/cf.jpg",
                            "categoryName": "Cà phê",
                            "unitPrice": 35000,
                            "quantity": 2,
                            "options": "Ít ngọt"
                        }
                    ]
                }
                """;

        var createReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.ofString(orderBody))
                .build();

        var createResp = client.send(createReq, HttpResponse.BodyHandlers.ofString());
        assertThat(createResp.statusCode()).isEqualTo(201);
        String body = createResp.body();
        assertThat(body).contains("ORD-");
        assertThat(body).contains("Nguyen Van A");
        assertThat(body).contains("Cà phê sữa đá");
        assertThat(body).contains("UNPAID");
        assertThat(body).contains("vietqr.io"); // Fallback or initiated VietQR URL

        // Extract order id and code
        int idIdx = body.indexOf("\"id\":");
        Long orderId = Long.parseLong(body.substring(idIdx + 5, body.indexOf(",", idIdx)));

        int codeIdx = body.indexOf("\"orderCode\":\"");
        String orderCode = body.substring(codeIdx + 13, body.indexOf("\"", codeIdx + 13));

        // 2. Customer views my orders
        var myReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/my"))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build();
        var myResp = client.send(myReq, HttpResponse.BodyHandlers.ofString());
        assertThat(myResp.statusCode()).isEqualTo(200);
        assertThat(myResp.body()).contains(orderCode);

        // 3. Webhook updates payment status to PAID
        String webhookBody = String.format("""
                {
                    "orderId": %d,
                    "orderCode": "%s",
                    "paymentStatus": "PAID",
                    "transactionCode": "TXN123456"
                }
                """, orderId, orderCode);

        var webhookReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/webhook/payment-status"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(webhookBody))
                .build();
        var webhookResp = client.send(webhookReq, HttpResponse.BodyHandlers.ofString());
        assertThat(webhookResp.statusCode()).isEqualTo(204);

        // 4. Verify order is now PAID and CONFIRMED
        var getReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + orderId))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build();
        var getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString());
        assertThat(getResp.statusCode()).isEqualTo(200);
        assertThat(getResp.body()).contains("\"paymentStatus\":\"PAID\"");
        assertThat(getResp.body()).contains("\"status\":\"CONFIRMED\"");

        // 5. Customer cannot access admin endpoint (401 or 403)
        var custAdminReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/admin"))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build();
        assertThat(client.send(custAdminReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isIn(401, 403);

        // 6. Admin can search and update order status
        var adminSearchReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/admin?search=" + orderCode))
                .header("Authorization", "Bearer " + adminToken)
                .GET()
                .build();
        var adminSearchResp = client.send(adminSearchReq, HttpResponse.BodyHandlers.ofString());
        assertThat(adminSearchResp.statusCode()).isEqualTo(200);
        assertThat(adminSearchResp.body()).contains(orderCode);

        // Admin updates status to COMPLETED
        var updateReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + orderId + "/status"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + adminToken)
                .PUT(HttpRequest.BodyPublishers.ofString("{\"status\":\"COMPLETED\"}"))
                .build();
        var updateResp = client.send(updateReq, HttpResponse.BodyHandlers.ofString());
        assertThat(updateResp.statusCode()).isEqualTo(200);
        assertThat(updateResp.body()).contains("\"status\":\"COMPLETED\"");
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
