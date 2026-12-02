package threet.coffee.order;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class OrderApplicationTests {

    @DynamicPropertySource
    static void signingKey(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.public-key", OrderTestTokens::publicKey);
        registry.add("app.services.catalog-url", OrderTestCatalog::url);
        registry.add("app.services.payment-url", OrderTestPayment::url);
        registry.add("app.internal.webhook-secret", () -> OrderTestPayment.TEST_SECRET);
    }

    @LocalServerPort
    int port;

    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    private String createTestToken(Long userId, String email, String role) {
        return OrderTestTokens.token(userId, email, role);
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
    void createOrderLifecycleRefreshCancelAndWebhookSecurity() throws Exception {
        String customerToken = createTestToken(201L, "customer@test.com", "ROLE_CUSTOMER");
        String adminToken = createTestToken(999L, "admin@test.com", "ROLE_ADMIN");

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

        // 0. If payment-service fails during VIETQR creation -> returns 502 (not 400) & preserves Idempotency-Key
        String idemKey = UUID.randomUUID().toString();
        OrderTestPayment.FAIL_NEXT_INITIATE.set(true);
        var failResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Idempotency-Key", idemKey)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.ofString(orderBody))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(failResp.statusCode()).isEqualTo(502);

        // 1. Retrying with the SAME Idempotency-Key succeeds cleanly with payOS qrCode
        var createResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Idempotency-Key", idemKey)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.ofString(orderBody))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(createResp.statusCode()).isEqualTo(201);
        JsonNode createdJson = mapper.readTree(createResp.body());
        assertThat(createdJson.path("orderCode").asText()).startsWith("ORD-");
        assertThat(createdJson.path("paymentStatus").asText()).isEqualTo("UNPAID");
        assertThat(createdJson.path("paymentInfo").path("qrCode").asText()).contains("VQR3T");
        assertThat(createdJson.path("paymentInfo").path("checkoutUrl").asText()).startsWith("https://pay.payos.vn/");
        assertThat(createResp.body()).doesNotContain("0388888888");

        Long orderId = createdJson.path("id").asLong();
        String orderCode = createdJson.path("orderCode").asText();

        // 1b. Idempotent retry returns paymentInfo (not null)
        var retryResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Idempotency-Key", idemKey)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.ofString(orderBody))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(retryResp.statusCode()).isEqualTo(201);
        assertThat(mapper.readTree(retryResp.body()).path("paymentInfo").path("qrCode").asText()).isNotBlank();

        // 1c. Refresh expired QR endpoint returns refreshed paymentInfo
        var refreshResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + orderId + "/payment/refresh"))
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(refreshResp.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(refreshResp.body()).path("paymentInfo").path("qrCode").asText()).contains("VQR3T");

        // 2. Customer views my orders
        var myResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/my"))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(myResp.statusCode()).isEqualTo(200);
        assertThat(myResp.body()).contains(orderCode);

        // 3. Webhook without secret or with Cf-Connecting-Ip is rejected (403)
        String webhookBody = String.format("""
                {"orderId":%d,"orderCode":"%s","paymentStatus":"PAID","transactionCode":"TXNPAYOS1"}
                """, orderId, orderCode);
        assertThat(client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/webhook/payment-status"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(webhookBody))
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
        assertThat(client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/webhook/payment-status"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", OrderTestPayment.TEST_SECRET)
                .header("Cf-Connecting-Ip", "1.2.3.4")
                .POST(HttpRequest.BodyPublishers.ofString(webhookBody))
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);

        // 3b. Valid webhook updates payment status to PAID and order status to CONFIRMED
        var webhookResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/webhook/payment-status"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", OrderTestPayment.TEST_SECRET)
                .POST(HttpRequest.BodyPublishers.ofString(webhookBody))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(webhookResp.statusCode()).isEqualTo(204);

        var getResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + orderId))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(getResp.statusCode()).isEqualTo(200);
        assertThat(getResp.body()).contains("\"paymentStatus\":\"PAID\"");
        assertThat(getResp.body()).contains("\"status\":\"CONFIRMED\"");

        // 4. Customer cannot access admin endpoint (401 or 403)
        assertThat(client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/admin"))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isIn(401, 403);

        // 5. Admin search & update status to COMPLETED
        var adminSearchResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/admin?search=" + orderCode))
                .header("Authorization", "Bearer " + adminToken)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(adminSearchResp.statusCode()).isEqualTo(200);
        assertThat(adminSearchResp.body()).contains(orderCode);

        var updateResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + orderId + "/status"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + adminToken)
                .PUT(HttpRequest.BodyPublishers.ofString("{\"status\":\"COMPLETED\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(updateResp.statusCode()).isEqualTo(200);
        assertThat(updateResp.body()).contains("\"status\":\"COMPLETED\"");

        // 6. Create another unpaid VIETQR order and cancel as Admin -> triggers internal/cancel/{id}
        var order2Resp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.ofString(orderBody))
                .build(), HttpResponse.BodyHandlers.ofString());
        Long order2Id = mapper.readTree(order2Resp.body()).path("id").asLong();
        int cancelsBefore = OrderTestPayment.CANCEL_COUNT.get();

        var adminCancelResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + order2Id + "/status"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + adminToken)
                .PUT(HttpRequest.BodyPublishers.ofString("{\"status\":\"CANCELLED\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(adminCancelResp.statusCode()).isEqualTo(200);
        assertThat(OrderTestPayment.CANCEL_COUNT.get()).isEqualTo(cancelsBefore + 1);

        // 6b. Late webhook on already CANCELLED order must NOT flip order to PAID/CONFIRMED
        String order2Code = mapper.readTree(order2Resp.body()).path("orderCode").asText();
        String lateWebhookBody = String.format("""
                {"orderId":%d,"orderCode":"%s","paymentStatus":"PAID","transactionCode":"TXNLATE1"}
                """, order2Id, order2Code);
        var lateWebhookResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/webhook/payment-status"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", OrderTestPayment.TEST_SECRET)
                .POST(HttpRequest.BodyPublishers.ofString(lateWebhookBody))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(lateWebhookResp.statusCode()).isEqualTo(204);

        var order2After = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + order2Id))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(order2After.statusCode()).isEqualTo(200);
        assertThat(order2After.body()).contains("\"status\":\"CANCELLED\"");
        assertThat(order2After.body()).contains("\"paymentStatus\":\"UNPAID\"");

        // 7. Admin cannot cancel an already PAID VIETQR order (409)
        var paidCancelResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + orderId + "/status"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + adminToken)
                .PUT(HttpRequest.BodyPublishers.ofString("{\"status\":\"CANCELLED\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(paidCancelResp.statusCode()).isEqualTo(409);

        // 8. Customer can cancel an unpaid VIETQR order -> triggers internal/cancel/{id}
        var order3Resp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.ofString(orderBody))
                .build(), HttpResponse.BodyHandlers.ofString());
        Long order3Id = mapper.readTree(order3Resp.body()).path("id").asLong();
        int cancelsBeforeCustomer = OrderTestPayment.CANCEL_COUNT.get();

        var customerCancelResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/" + order3Id + "/cancel"))
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(customerCancelResp.statusCode()).isEqualTo(200);
        assertThat(customerCancelResp.body()).contains("\"status\":\"CANCELLED\"");
        assertThat(OrderTestPayment.CANCEL_COUNT.get()).isEqualTo(cancelsBeforeCustomer + 1);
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
