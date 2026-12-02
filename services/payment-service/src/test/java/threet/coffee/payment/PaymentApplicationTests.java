package threet.coffee.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import threet.coffee.payment.service.PayosSignatureUtil;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PaymentApplicationTests {

    private static final String TEST_INTERNAL_SECRET = "test-internal-secret-value";
    private static final String TEST_CLIENT_ID = "test-client-id";
    private static final String TEST_API_KEY = "test-api-key";
    private static final String TEST_CHECKSUM_KEY = "test-checksum-key-1234567890";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final HttpServer MOCK_SERVER;
    private static final Map<Long, String> REMOTE_STATUS = new ConcurrentHashMap<>();
    private static final AtomicInteger ORDER_WEBHOOK_COUNT = new AtomicInteger(0);
    private static volatile String lastOrderWebhookSecret;

    static {
        try {
            MOCK_SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            MOCK_SERVER.createContext("/v2/payment-requests", exchange -> {
                String path = exchange.getRequestURI().getPath();
                String method = exchange.getRequestMethod();

                if (!TEST_CLIENT_ID.equals(exchange.getRequestHeaders().getFirst("x-client-id"))
                        || !TEST_API_KEY.equals(exchange.getRequestHeaders().getFirst("x-api-key"))) {
                    sendJson(exchange, 401, "{\"code\":\"401\",\"desc\":\"Unauthorized\"}");
                    return;
                }

                if ("POST".equals(method) && "/v2/payment-requests".equals(path)) {
                    byte[] raw = exchange.getRequestBody().readAllBytes();
                    JsonNode req = MAPPER.readTree(raw);
                    long orderCode = req.path("orderCode").asLong();
                    long amount = req.path("amount").asLong();
                    String desc = req.path("description").asText();
                    String returnUrl = req.path("returnUrl").asText();
                    String cancelUrl = req.path("cancelUrl").asText();
                    String expectedSig = PayosSignatureUtil.signPaymentRequest(
                            amount, cancelUrl, desc, orderCode, returnUrl, TEST_CHECKSUM_KEY);
                    if (!expectedSig.equals(req.path("signature").asText())) {
                        sendJson(exchange, 400, "{\"code\":\"20\",\"desc\":\"Invalid signature\"}");
                        return;
                    }
                    REMOTE_STATUS.putIfAbsent(orderCode, "PENDING");
                    String resp = String.format("""
                            {
                              "code": "00",
                              "desc": "success",
                              "data": {
                                "bin": "970422",
                                "accountNumber": "VQR3T99990001",
                                "accountName": "NGUYEN VAN TEST",
                                "amount": %d,
                                "description": "%s",
                                "orderCode": %d,
                                "paymentLinkId": "plink_%d",
                                "status": "PENDING",
                                "checkoutUrl": "https://pay.payos.vn/web/plink_%d",
                                "qrCode": "00020101021238570010A000000727012700069704220113VQR3T9999000153037045405%d5802VN6304ABCD"
                              }
                            }
                            """, amount, desc, orderCode, orderCode, orderCode, amount);
                    sendJson(exchange, 200, resp);
                    return;
                }

                if ("POST".equals(method) && path.endsWith("/cancel")) {
                    String[] segs = path.split("/");
                    long orderCode = Long.parseLong(segs[3]);
                    REMOTE_STATUS.put(orderCode, "CANCELLED");
                    sendJson(exchange, 200, String.format("{\"code\":\"00\",\"desc\":\"success\",\"data\":{\"orderCode\":%d,\"status\":\"CANCELLED\"}}", orderCode));
                    return;
                }

                if ("GET".equals(method) && path.startsWith("/v2/payment-requests/")) {
                    long orderCode = Long.parseLong(path.substring("/v2/payment-requests/".length()));
                    String st = REMOTE_STATUS.getOrDefault(orderCode, "PENDING");
                    sendJson(exchange, 200, String.format("{\"code\":\"00\",\"desc\":\"success\",\"data\":{\"id\":\"plink_%d\",\"orderCode\":%d,\"amount\":75000,\"amountPaid\":%d,\"amountRemaining\":%d,\"status\":\"%s\"}}",
                            orderCode, orderCode, "PAID".equals(st) ? 75000 : 0, "PAID".equals(st) ? 0 : 75000, st));
                    return;
                }

                sendJson(exchange, 404, "{}");
            });

            MOCK_SERVER.createContext("/api/orders/webhook/payment-status", exchange -> {
                lastOrderWebhookSecret = exchange.getRequestHeaders().getFirst("X-Internal-Secret");
                ORDER_WEBHOOK_COUNT.incrementAndGet();
                sendJson(exchange, 204, "");
            });
            MOCK_SERVER.start();
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    @AfterAll
    static void stopMockServer() {
        MOCK_SERVER.stop(0);
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        String baseUrl = "http://127.0.0.1:" + MOCK_SERVER.getAddress().getPort();
        registry.add("app.security.jwt.public-key", PaymentTestTokens::publicKey);
        registry.add("app.payos.base-url", () -> baseUrl);
        registry.add("app.payos.client-id", () -> TEST_CLIENT_ID);
        registry.add("app.payos.api-key", () -> TEST_API_KEY);
        registry.add("app.payos.checksum-key", () -> TEST_CHECKSUM_KEY);
        registry.add("app.services.order-url", () -> baseUrl);
        registry.add("app.internal.webhook-secret", () -> TEST_INTERNAL_SECRET);
    }

    @LocalServerPort
    int port;

    private final HttpClient client = HttpClient.newHttpClient();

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
    void payosFlowWebhookSyncCancelAndSecurity() throws Exception {
        String customerToken = PaymentTestTokens.token(101L, "user@test.com", "CUSTOMER");
        String otherCustomerToken = PaymentTestTokens.token(102L, "other@test.com", "CUSTOMER");
        String forgedToken = PaymentTestTokens.forgedUnsignedToken(101L, "ADMIN");

        // 0. Internal endpoints reject missing secret or Cf-Connecting-Ip header
        String initiateBody = """
                {
                    "orderId": 2001,
                    "orderCode": "ORD-20261202-001",
                    "userId": 101,
                    "amount": 75000,
                    "paymentMethod": "VIETQR"
                }
                """;
        var noSecretReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/initiate"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(initiateBody))
                .build();
        assertThat(client.send(noSecretReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);

        var cfTunnelReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/initiate"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", TEST_INTERNAL_SECRET)
                .header("Cf-Connecting-Ip", "1.2.3.4")
                .POST(HttpRequest.BodyPublishers.ofString(initiateBody))
                .build();
        assertThat(client.send(cfTunnelReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);

        // 1. Initiate real payOS VietQR payment with valid internal secret
        var initReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/initiate"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", TEST_INTERNAL_SECRET)
                .POST(HttpRequest.BodyPublishers.ofString(initiateBody))
                .build();
        var initResp = client.send(initReq, HttpResponse.BodyHandlers.ofString());
        assertThat(initResp.statusCode()).isEqualTo(201);
        JsonNode initJson = MAPPER.readTree(initResp.body());
        String txCode = initJson.path("transactionCode").asText();
        assertThat(txCode).startsWith("TXN");
        assertThat(initJson.path("qrCode").asText()).contains("VQR3T99990001");
        assertThat(initJson.path("accountNo").asText()).isEqualTo("VQR3T99990001");
        assertThat(initJson.path("bankName").asText()).isEqualTo("MB Bank");
        assertThat(initResp.body()).doesNotContain("0388888888");
        assertThat(initResp.body()).doesNotContain("vietqr.io");

        // 2. Forged unsigned JWT is rejected (401), other user is rejected (403)
        var forgedReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/transaction/" + txCode))
                .header("Authorization", "Bearer " + forgedToken)
                .GET()
                .build();
        assertThat(client.send(forgedReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);

        var otherReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/transaction/" + txCode))
                .header("Authorization", "Bearer " + otherCustomerToken)
                .GET()
                .build();
        assertThat(client.send(otherReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);

        // 3. Old mock endpoint is removed
        var mockReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/" + txCode + "/confirm-mock"))
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        assertThat(client.send(mockReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isIn(404, 405, 403);

        // 4. Read internal order payment works with X-Internal-Secret
        var internalReadReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/order/2001"))
                .header("X-Internal-Secret", TEST_INTERNAL_SECRET)
                .GET()
                .build();
        assertThat(client.send(internalReadReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // Extract payosOrderCode from checkoutUrl (".../plink_<orderCode>")
        String checkoutUrl = initJson.path("checkoutUrl").asText();
        long payosOrderCode = Long.parseLong(checkoutUrl.substring(checkoutUrl.lastIndexOf("plink_") + 6));

        // 5. Invalid signature webhook is rejected (401)
        String badWebhook = String.format("""
                {"code":"00","desc":"success","success":true,"data":{"orderCode":%d,"amount":75000,"code":"00"},"signature":"bad"}
                """, payosOrderCode);
        var badWebhookReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/payos/webhook"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(badWebhook))
                .build();
        assertThat(client.send(badWebhookReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);

        // 6. Signed test ping (orderCode=123) succeeds (200)
        Map<String, Object> pingData = new LinkedHashMap<>();
        pingData.put("orderCode", 123);
        pingData.put("amount", 3000);
        pingData.put("code", "00");
        String pingSig = PayosSignatureUtil.hmacSha256Hex(PayosSignatureUtil.buildSortedQueryString(pingData), TEST_CHECKSUM_KEY);
        String pingPayload = MAPPER.writeValueAsString(Map.of("code", "00", "success", true, "data", pingData, "signature", pingSig));
        var pingReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/payos/webhook"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(pingPayload))
                .build();
        assertThat(client.send(pingReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 7. Signed valid webhook marks SUCCESS and notifies order-service once (idempotent on replay)
        int beforeWebhookCount = ORDER_WEBHOOK_COUNT.get();
        Map<String, Object> paidData = new LinkedHashMap<>();
        paidData.put("orderCode", payosOrderCode);
        paidData.put("amount", 75000);
        paidData.put("description", "3T 20261202001");
        paidData.put("code", "00");
        String paidSig = PayosSignatureUtil.hmacSha256Hex(PayosSignatureUtil.buildSortedQueryString(paidData), TEST_CHECKSUM_KEY);
        String paidPayload = MAPPER.writeValueAsString(Map.of("code", "00", "desc", "success", "success", true, "data", paidData, "signature", paidSig));

        var paidReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/payos/webhook"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(paidPayload))
                .build();
        assertThat(client.send(paidReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        assertThat(ORDER_WEBHOOK_COUNT.get()).isEqualTo(beforeWebhookCount + 1);
        assertThat(lastOrderWebhookSecret).isEqualTo(TEST_INTERNAL_SECRET);

        // Replay webhook -> idempotent, no second notification to order-service
        assertThat(client.send(paidReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        assertThat(ORDER_WEBHOOK_COUNT.get()).isEqualTo(beforeWebhookCount + 1);

        // Verify transaction is now SUCCESS
        var getReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/transaction/" + txCode))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build();
        var getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString());
        assertThat(getResp.statusCode()).isEqualTo(200);
        assertThat(getResp.body()).contains("\"status\":\"SUCCESS\"");

        // 8. Cancel on already-paid order returns 409 Conflict
        var cancelPaidReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/cancel/2001"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", TEST_INTERNAL_SECRET)
                .POST(HttpRequest.BodyPublishers.ofString("{\"reason\":\"Khách hủy\"}"))
                .build();
        assertThat(client.send(cancelPaidReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(409);
    }

    @Test
    void activeSyncAndLateWebhookAfterCancel() throws Exception {
        String customerToken = PaymentTestTokens.token(101L, "user@test.com", "CUSTOMER");

        // Create second order for sync test
        String body2 = """
                {"orderId":2002,"orderCode":"ORD-20261202-002","userId":101,"amount":75000,"paymentMethod":"VIETQR"}
                """;
        var init2 = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/initiate"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", TEST_INTERNAL_SECRET)
                .POST(HttpRequest.BodyPublishers.ofString(body2))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(init2.statusCode()).isEqualTo(201);
        JsonNode initJson2 = MAPPER.readTree(init2.body());
        String txCode2 = initJson2.path("transactionCode").asText();
        String checkout2 = initJson2.path("checkoutUrl").asText();
        long payosCode2 = Long.parseLong(checkout2.substring(checkout2.lastIndexOf("plink_") + 6));

        // Simulate payOS already marked PAID remotely before webhook arrived
        REMOTE_STATUS.put(payosCode2, "PAID");
        var syncResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/transaction/" + txCode2 + "/sync"))
                .header("Authorization", "Bearer " + customerToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(syncResp.statusCode()).isEqualTo(200);
        assertThat(syncResp.body()).contains("\"paid\":true");
        assertThat(syncResp.body()).contains("\"status\":\"SUCCESS\"");

        // Create third order -> cancel -> late webhook marks PAID_AFTER_CANCEL without firing PAID
        String body3 = """
                {"orderId":2003,"orderCode":"ORD-20261202-003","userId":101,"amount":75000,"paymentMethod":"VIETQR"}
                """;
        var init3 = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/initiate"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", TEST_INTERNAL_SECRET)
                .POST(HttpRequest.BodyPublishers.ofString(body3))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(init3.statusCode()).isEqualTo(201);
        JsonNode initJson3 = MAPPER.readTree(init3.body());
        String txCode3 = initJson3.path("transactionCode").asText();
        String checkout3 = initJson3.path("checkoutUrl").asText();
        long payosCode3 = Long.parseLong(checkout3.substring(checkout3.lastIndexOf("plink_") + 6));

        var cancel3 = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/internal/cancel/2003"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", TEST_INTERNAL_SECRET)
                .POST(HttpRequest.BodyPublishers.ofString("{\"reason\":\"User cancelled\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(cancel3.statusCode()).isEqualTo(204);

        int beforeLate = ORDER_WEBHOOK_COUNT.get();
        Map<String, Object> lateData = new LinkedHashMap<>();
        lateData.put("orderCode", payosCode3);
        lateData.put("amount", 75000);
        lateData.put("code", "00");
        String lateSig = PayosSignatureUtil.hmacSha256Hex(PayosSignatureUtil.buildSortedQueryString(lateData), TEST_CHECKSUM_KEY);
        String latePayload = MAPPER.writeValueAsString(Map.of("code", "00", "success", true, "data", lateData, "signature", lateSig));

        var lateResp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/payos/webhook"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(latePayload))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(lateResp.statusCode()).isEqualTo(200);
        assertThat(ORDER_WEBHOOK_COUNT.get()).isEqualTo(beforeLate);

        var tx3Resp = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/payments/transaction/" + txCode3))
                .header("Authorization", "Bearer " + customerToken)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(tx3Resp.body()).contains("\"status\":\"PAID_AFTER_CANCEL\"");
    }

    @Test
    void managementDetailsAreNotPublic() throws Exception {
        assertThat(get("/actuator/env").statusCode()).isIn(401, 403);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static void sendJson(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }
}
