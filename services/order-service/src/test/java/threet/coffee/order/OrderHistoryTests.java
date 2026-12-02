package threet.coffee.order;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import threet.coffee.order.entity.Order;
import threet.coffee.order.entity.OrderItem;
import threet.coffee.order.repository.OrderRepository;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class OrderHistoryTests {
    static final AtomicInteger paymentCalls = new AtomicInteger();
    static volatile int paymentStatus = 200;
    static volatile String paymentBearer;
    static final HttpServer payments;
    static {
        try {
            payments = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            payments.createContext("/api/payments/order/", exchange -> {
                paymentCalls.incrementAndGet();
                paymentBearer = exchange.getRequestHeaders().getFirst("Authorization");
                byte[] body = "{\"transactionCode\":\"TXN123\",\"status\":\"PENDING\",\"vietqrUrl\":\"https://example.com/qr.png\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(paymentStatus, body.length);
                exchange.getResponseBody().write(body); exchange.close();
            });
            payments.start();
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:orderhistory;MODE=MySQL;DB_CLOSE_DELAY=-1");
        registry.add("app.security.jwt.public-key", OrderTestTokens::publicKey);
        registry.add("app.services.catalog-url", OrderTestCatalog::url);
        registry.add("app.services.payment-url", () -> "http://127.0.0.1:" + payments.getAddress().getPort());
        registry.add("app.internal.webhook-secret", () -> "history-test-secret");
    }
    @AfterAll static void stop() { payments.stop(0); }
    @LocalServerPort int port;
    @Autowired OrderRepository orders;
    final HttpClient http = HttpClient.newHttpClient();
    final ObjectMapper mapper = new ObjectMapper();
    final List<Order> fixtures = new ArrayList<>();

    @BeforeEach void reset() { paymentCalls.set(0); paymentStatus = 200; paymentBearer = null; }
    @AfterEach void cleanup() { orders.deleteAll(fixtures); }

    Order seed(long user, String code, String status) {
        var order = new Order();
        order.setUserId(user); order.setOrderCode(code); order.setStatus(status);
        order.setCustomerName("Saved Customer"); order.setCustomerPhone("0348901578");
        order.setShippingAddress("Saved Address"); order.setPaymentMethod("VIETQR"); order.setPaymentStatus("UNPAID");
        order.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        order.setSubtotal(50000L); order.setShippingFee(15000L); order.setTotalAmount(65000L);
        var item = new OrderItem();
        item.setProductId(999L); item.setProductName("Saved Coffee"); item.setUnitPrice(25000L);
        item.setProductImage("https://example.com/saved-coffee.jpg");
        item.setQuantity(2); item.setSubtotal(50000L); item.setOptions("Less ice"); order.addItem(item);
        var saved = orders.save(order); fixtures.add(saved); return saved;
    }
    String token(long user) { return OrderTestTokens.token(user, "user@test.local", "CUSTOMER"); }
    HttpResponse<String> get(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders" + path)).GET();
        if (token != null) request.header("Authorization", "Bearer " + token);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    JsonNode history(String query, long user) throws Exception {
        var response = get("/my" + query, token(user));
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    HttpResponse<String> write(String method, String path, String body, String access) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders" + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (method.equals("POST") && path.isEmpty()) request.header("Idempotency-Key", java.util.UUID.randomUUID().toString());
        if (access != null) request.header("Authorization", "Bearer " + access);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test void onlyTheOwnerCanCancelUnpaidOrdersBeforePreparation() throws Exception {
        for (String status : new String[]{"PENDING", "CONFIRMED"}) {
            var order = seed(601, "ORD-CANCEL-" + status, status);
            assertThat(write("POST", "/" + order.getId() + "/cancel", "", null).statusCode()).isEqualTo(401);
            assertThat(write("POST", "/" + order.getId() + "/cancel", "", token(602)).statusCode()).isEqualTo(403);
            var response = write("POST", "/" + order.getId() + "/cancel", "", token(601));
            assertThat(response.statusCode()).isEqualTo(200);
            var cancelled = mapper.readTree(response.body());
            assertThat(cancelled.path("status").asText()).isEqualTo("CANCELLED");
            assertThat(cancelled.path("totalAmount").asLong()).isEqualTo(65000);
            assertThat(cancelled.path("items").get(0).path("productImage").asText()).isEqualTo("https://example.com/saved-coffee.jpg");
            assertThat(orders.findById(order.getId()).orElseThrow().getStatus()).isEqualTo("CANCELLED");
        }
        assertThat(history("?status=CANCELLED", 601).path("totalElements").asInt()).isEqualTo(2);
        assertThat(paymentCalls).hasValue(0);
        for (String status : new String[]{"PREPARING", "SHIPPING", "COMPLETED"}) {
            var order = seed(601, "ORD-NO-CANCEL-" + status, status);
            assertThat(write("POST", "/" + order.getId() + "/cancel", "", token(601)).statusCode()).isEqualTo(409);
            assertThat(orders.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(status);
        }
        var paid = seed(601, "ORD-PAID", "CONFIRMED"); paid.setPaymentStatus("PAID"); orders.save(paid);
        assertThat(write("POST", "/" + paid.getId() + "/cancel", "", token(601)).statusCode()).isEqualTo(409);
        assertThat(write("POST", "/99999999/cancel", "", token(601)).statusCode()).isEqualTo(404);
    }

    @Test void repeatedCancellationIsSafeAndLateUpdatesCannotReviveACancelledOrder() throws Exception {
        var order = seed(603, "ORD-CANCEL-RETRY", "CONFIRMED");
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> write("POST", "/" + order.getId() + "/cancel", "", token(603)).statusCode());
            var second = executor.submit(() -> write("POST", "/" + order.getId() + "/cancel", "", token(603)).statusCode());
            assertThat(first.get()).isEqualTo(200); assertThat(second.get()).isEqualTo(200);
        }
        String admin = OrderTestTokens.token(999, "admin@test.local", "ADMIN");
        assertThat(write("PUT", "/" + order.getId() + "/status", "{\"status\":\"CONFIRMED\"}", admin).statusCode()).isEqualTo(409);
        assertThat(write("POST", "/webhook/payment-status", "{\"orderId\":" + order.getId() + ",\"paymentStatus\":\"PAID\"}", null).statusCode()).isEqualTo(403);
        var webhookReq = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/webhook/payment-status"))
                .header("Content-Type", "application/json")
                .header("X-Internal-Secret", "history-test-secret")
                .POST(HttpRequest.BodyPublishers.ofString("{\"orderId\":" + order.getId() + ",\"paymentStatus\":\"PAID\"}"))
                .build();
        assertThat(http.send(webhookReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(204);
        var stored = orders.findById(order.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo("CANCELLED");
        assertThat(stored.getPaymentStatus()).isEqualTo("UNPAID");
    }

    @Test void aCreatedOrderAppearsInTheVeryNextHistoryRequest() throws Exception {
        String access = token(604);
        assertThat(history("", 604).path("content").size()).isZero();
        String body = """
                {"customerName":"New Customer","customerPhone":"0348901578","shippingAddress":"Ha Noi",
                 "paymentMethod":"COD","items":[{"productId":1,"productName":"Coffee","productImage":"https://example.com/coffee.jpg","unitPrice":35000,"quantity":1}]}
                """;
        var response = write("POST", "", body, access);
        assertThat(response.statusCode()).isEqualTo(201);
        var created = mapper.readTree(response.body());
        fixtures.add(orders.findById(created.path("id").asLong()).orElseThrow());
        var result = history("", 604);
        assertThat(result.path("content").get(0).path("id").asLong()).isEqualTo(created.path("id").asLong());
        assertThat(result.path("content").get(0).path("items").get(0).path("productImage").asText()).isEqualTo("https://example.com/coffee.jpg");
    }

    @Test void historyIsPrivateAndDoesNotTrustUnsignedExpiredOrForgedUserClaims() throws Exception {
        seed(501, "ORD-PRIVATE", "COMPLETED");
        assertThat(get("/my", null).statusCode()).isEqualTo(401);
        String unsigned = "eyJhbGciOiJub25lIn0.eyJzdWIiOiI1MDEifQ.";
        assertThat(get("/my", unsigned).statusCode()).isEqualTo(401);
        String expired = Jwts.builder().subject("501").expiration(Date.from(Instant.now().minusSeconds(5))).signWith(OrderTestTokens.KEYS.getPrivate()).compact();
        assertThat(get("/my", expired).statusCode()).isEqualTo(401);
        String mismatched = Jwts.builder().subject("502").claim("userId", 501).expiration(Date.from(Instant.now().plusSeconds(300))).signWith(OrderTestTokens.KEYS.getPrivate()).compact();
        assertThat(mapper.readTree(get("/my?userId=501", mismatched).body()).path("totalElements").asLong()).isZero();
        assertThat(history("?userId=501", 502).path("totalElements").asLong()).isZero();
    }

    @Test void historyUsesSavedSnapshotsWithNoCallsToPaymentEvenDuringAnOutage() throws Exception {
        seed(503, "ORD-SNAPSHOT", "COMPLETED"); paymentStatus = 503;
        var result = history("", 503);
        assertThat(result.path("totalElements").asInt()).isEqualTo(1);
        var order = result.path("content").get(0);
        assertThat(order.path("paymentInfo").isNull()).isTrue();
        assertThat(order.path("customerName").asText()).isEqualTo("Saved Customer");
        assertThat(order.path("items").get(0).path("productName").asText()).isEqualTo("Saved Coffee");
        assertThat(order.path("items").get(0).path("unitPrice").asLong()).isEqualTo(25000);
        assertThat(order.path("totalAmount").asLong()).isEqualTo(65000);
        assertThat(paymentCalls).hasValue(0);
    }

    @Test void filteringAndPaginationAreScopedToOwnerAndStableNewestFirst() throws Exception {
        var first = seed(504, "ORD-100%", "COMPLETED");
        var second = seed(504, "ORD-200_", "PENDING");
        var third = seed(504, "ORD-300", "COMPLETED");
        seed(505, "ORD-FOREIGN", "COMPLETED");
        List<Long> ids = new ArrayList<>();
        for (int page = 0; page < 2; page++) {
            var result = history("?size=2&page=" + page + "&sort=id,asc", 504);
            assertThat(result.path("totalElements").asInt()).isEqualTo(3);
            for (JsonNode order : result.path("content")) ids.add(order.path("id").asLong());
        }
        assertThat(ids).containsExactly(third.getId(), second.getId(), first.getId());
        assertThat(history("?status=completed", 504).path("totalElements").asInt()).isEqualTo(2);
        assertThat(history("?search=%25", 504).path("totalElements").asInt()).isEqualTo(1);
        assertThat(history("?search=_", 504).path("totalElements").asInt()).isEqualTo(1);
        assertThat(history("?search=ord-300&status=COMPLETED", 504).path("totalElements").asInt()).isEqualTo(1);
        assertThat(history("?search=FOREIGN", 504).path("totalElements").asInt()).isZero();
        assertThat(history("?page=99", 504).path("content").size()).isZero();
    }

    @Test void invalidFiltersAreRejectedWithoutServerErrors() throws Exception {
        for (String query : new String[]{"?page=-1", "?size=0", "?size=101", "?status=NOT_A_STATUS", "?search=" + "x".repeat(101)}) {
            assertThat(get("/my" + query, token(506)).statusCode()).as(query).isEqualTo(400);
        }
    }

    @Test void trackingReadsTheLatestPersistedFulfillmentState() throws Exception {
        var order = seed(511, "ORD-TRACKING", "PENDING");
        String access = token(511);
        String admin = OrderTestTokens.token(999, "admin@test.local", "ADMIN");
        for (String status : new String[]{"CONFIRMED", "PREPARING", "SHIPPING", "COMPLETED"}) {
            assertThat(write("PUT", "/" + order.getId() + "/status", "{\"status\":\"" + status + "\"}", admin).statusCode()).isEqualTo(200);
            int calls = paymentCalls.get();
            var result = get("/" + order.getId() + "?includePayment=false", access);
            assertThat(result.statusCode()).isEqualTo(200);
            var snapshot = mapper.readTree(result.body());
            assertThat(snapshot.path("status").asText()).isEqualTo(status);
            assertThat(snapshot.path("updatedAt").asText()).isNotBlank();
            assertThat(paymentCalls).hasValue(calls);
        }
    }

    @Test void orderDetailsRemainAvailableWithoutPaymentAndStillEnforceOwnership() throws Exception {
        var order = seed(509, "ORD-DETAIL-SNAPSHOT", "PENDING");
        paymentStatus = 503;
        var detail = get("/" + order.getId() + "?includePayment=false", token(509));
        assertThat(detail.statusCode()).isEqualTo(200);
        var snapshot = mapper.readTree(detail.body());
        assertThat(snapshot.path("paymentInfo").isNull()).isTrue();
        assertThat(snapshot.path("items").get(0).path("productImage").asText()).isEqualTo("https://example.com/saved-coffee.jpg");
        assertThat(snapshot.path("totalAmount").asLong()).isEqualTo(65000);
        assertThat(paymentCalls).hasValue(0);
        assertThat(get("/" + order.getId() + "?includePayment=false", token(510)).statusCode()).isEqualTo(403);
        assertThat(get("/99999999?includePayment=false", token(509)).statusCode()).isEqualTo(404);
        assertThat(get("/" + order.getId() + "?includePayment=false", null).statusCode()).isEqualTo(401);
        assertThat(paymentCalls).hasValue(0);
    }

    @Test void paymentDetailsAreOnDemandAndUnauthorizedReadsNeverCallPayment() throws Exception {
        var order = seed(507, "ORD-DETAIL", "PENDING");
        assertThat(get("/" + order.getId(), token(508)).statusCode()).isEqualTo(403);
        assertThat(paymentCalls).hasValue(0);
        String access = token(507);
        var detail = get("/" + order.getId(), access);
        assertThat(detail.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(detail.body()).path("paymentInfo").path("transactionCode").asText()).isEqualTo("TXN123");
        assertThat(paymentBearer).isEqualTo("Bearer " + access);
        paymentStatus = 503;
        var outage = get("/" + order.getId(), token(507));
        assertThat(outage.statusCode()).isEqualTo(200);
        assertThat(mapper.readTree(outage.body()).path("paymentInfo").isNull()).isTrue();
        assertThat(get("/99999999", token(507)).statusCode()).isEqualTo(404);
    }
}
