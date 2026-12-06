package threet.coffee.order;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import threet.coffee.order.repository.OrderRepository;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SafeOrderCreationTests {
    static volatile int catalogStatus = 200;
    static volatile int price = 35000;
    static volatile boolean available = true;
    static final AtomicInteger catalogCalls = new AtomicInteger();
    static final AtomicInteger paymentCalls = new AtomicInteger();
    static final HttpServer upstream;
    static {
        try {
            upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            upstream.createContext("/api/products/", exchange -> {
                catalogCalls.incrementAndGet();
                byte[] body = ("{\"id\":1,\"name\":\"Official Coffee\",\"price\":" + price + ",\"available\":" + available
                        + ",\"imageUrl\":\"https://example.com/official.jpg\",\"categoryName\":\"Official Category\"}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json"); exchange.sendResponseHeaders(catalogStatus, body.length);
                exchange.getResponseBody().write(body); exchange.close();
            });
            upstream.createContext("/api/payments/internal/initiate", exchange -> {
                paymentCalls.incrementAndGet();
                byte[] body = "{\"transactionCode\":\"TXN-SAFE\",\"status\":\"PENDING\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json"); exchange.sendResponseHeaders(201, body.length);
                exchange.getResponseBody().write(body); exchange.close();
            });
            upstream.start();
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    @DynamicPropertySource static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:safeordercreation;MODE=MySQL;DB_CLOSE_DELAY=-1");
        registry.add("app.security.jwt.public-key", OrderTestTokens::publicKey);
        registry.add("app.services.catalog-url", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
        registry.add("app.services.payment-url", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
    }
    @AfterAll static void stop() { upstream.stop(0); }
    @BeforeEach void reset() { catalogStatus = 200; price = 35000; available = true; catalogCalls.set(0); paymentCalls.set(0); }
    @AfterEach void cleanup() { orders.deleteAll(); }
    @LocalServerPort int port;
    @Autowired OrderRepository orders;
    @Autowired JdbcTemplate jdbc;
    final ObjectMapper mapper = new ObjectMapper();
    final HttpClient client = HttpClient.newHttpClient();

    String body(int quantity, int quote) {
        return """
            {"customerName":"Buyer","customerPhone":"0348901578","shippingAddress":"Ha Noi","paymentMethod":"COD",
             "items":[{"productId":1,"productName":"Untrusted Name","productImage":"https://bad.local/image","categoryName":"Untrusted Category","unitPrice":%d,"quantity":%d,"options":"Less ice"}]}
            """.formatted(quote, quantity);
    }
    HttpResponse<String> create(long user, String key, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders"))
                .header("Content-Type", "application/json").header("Authorization", "Bearer " + OrderTestTokens.token(user, "user@local", "CUSTOMER"))
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (key != null) request.header("Idempotency-Key", key);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    JsonNode created(long user, String key, String body) throws Exception {
        var result = create(user, key, body);
        assertThat(result.statusCode()).as(result.body()).isEqualTo(201);
        return mapper.readTree(result.body());
    }
    String key() { return UUID.randomUUID().toString(); }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "090abc1234", "abcdef", "12345678", "1234567890123456",
            "+84901234567", "090 123 4567", "(090)1234567", "090-123-4567", "０９０１２３４５６７"})
    void invalidPhonesDoNotCreateOrdersOrCallDependencies(String phone) throws Exception {
        var response = create(710, key(), body(1, 35000).replace("0348901578", phone));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(orders.count()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_submissions", Integer.class)).isZero();
        assertThat(catalogCalls).hasValue(0);
        assertThat(paymentCalls).hasValue(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0901234567", "123456789", "123456789012345", " 0901234567 "})
    void validDigitPhonesPreserveLeadingZeroAndTrimOuterWhitespace(String phone) throws Exception {
        var result = created(711, key(), body(1, 35000).replace("0348901578", phone));
        assertThat(result.path("customerPhone").asText()).isEqualTo(phone.trim());
        assertThat(orders.count()).isEqualTo(1);
    }

    @Test void snapshotsAndTotalsComeFromCatalogAndPriceChangesRequireConfirmation() throws Exception {
        assertThat(create(701, key(), body(2, 1)).statusCode()).isEqualTo(409);
        assertThat(orders.count()).isZero();
        var result = created(701, key(), body(2, 35000));
        var item = result.path("items").get(0);
        assertThat(item.path("productName").asText()).isEqualTo("Official Coffee");
        assertThat(item.path("productImage").asText()).isEqualTo("https://example.com/official.jpg");
        assertThat(item.path("categoryName").asText()).isEqualTo("Official Category");
        assertThat(item.path("unitPrice").asLong()).isEqualTo(35000);
        assertThat(result.path("subtotal").asLong()).isEqualTo(70000);
        assertThat(result.path("totalAmount").asLong()).isEqualTo(85000);
    }

    @Test void unavailableMissingAndFailingCatalogDoNotCreateOrdersOrConsumeRetryKeys() throws Exception {
        String key = key();
        available = false;
        assertThat(create(702, key, body(1, 35000)).statusCode()).isEqualTo(409);
        catalogStatus = 404;
        assertThat(create(702, key, body(1, 35000)).statusCode()).isEqualTo(409);
        catalogStatus = 500;
        assertThat(create(702, key, body(1, 35000)).statusCode()).isEqualTo(503);
        catalogStatus = 200; available = true; price = 0;
        assertThat(create(702, key, body(1, 35000)).statusCode()).isEqualTo(503);
        assertThat(orders.count()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_submissions", Integer.class)).isZero();
        assertThat(paymentCalls).hasValue(0);
        price = 35000;
        created(702, key, body(1, 35000));
    }

    @Test void concurrentRetriesCreateOnlyOneOrderAndOnePaymentInitiation() throws Exception {
        String key = key(), body = body(2, 35000);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> created(703, key, body).path("id").asLong());
            var second = executor.submit(() -> created(703, key, body).path("id").asLong());
            assertThat(first.get()).isEqualTo(second.get());
        }
        assertThat(orders.count()).isEqualTo(1);
        assertThat(catalogCalls).hasValue(1);
        assertThat(paymentCalls).hasValue(1);
    }

    @Test void sameRequestReturnsItsOriginalOrderEvenIfCatalogIsNowUnavailable() throws Exception {
        String key = key(), body = body(1, 35000);
        var first = created(704, key, body);
        catalogStatus = 503; price = 99000;
        var retry = created(704, key.toUpperCase(), body);
        assertThat(retry.path("id").asLong()).isEqualTo(first.path("id").asLong());
        assertThat(retry.path("totalAmount").asLong()).isEqualTo(first.path("totalAmount").asLong());
        assertThat(catalogCalls).hasValue(1);
        assertThat(paymentCalls).hasValue(1);
    }

    @Test void retryKeysAreScopedToOwnerAndCannotBeReusedForDifferentContents() throws Exception {
        String key = key();
        var first = created(705, key, body(1, 35000));
        assertThat(create(705, key, body(2, 35000)).statusCode()).isEqualTo(409);
        var other = created(706, key, body(1, 35000));
        assertThat(other.path("id").asLong()).isNotEqualTo(first.path("id").asLong());
        var next = created(705, key(), body(1, 35000));
        assertThat(next.path("id").asLong()).isNotEqualTo(first.path("id").asLong());
        assertThat(orders.count()).isEqualTo(3);
    }

    @Test void malformedKeysAndQuantitiesFailBeforeAnyCatalogOrPaymentCall() throws Exception {
        assertThat(create(707, null, body(1, 35000)).statusCode()).isEqualTo(400);
        assertThat(create(707, "invalid", body(1, 35000)).statusCode()).isEqualTo(400);
        for (int quantity : new int[]{-1, 0, 100}) assertThat(create(707, key(), body(quantity, 35000)).statusCode()).isEqualTo(400);
        assertThat(create(707, key(), body(1, 35000).replace("COD", "UNSUPPORTED")).statusCode()).isEqualTo(400);
        assertThat(catalogCalls).hasValue(0);
        assertThat(paymentCalls).hasValue(0);
    }

    @Test void repeatedProductLinesAreMergedAndTotalQuantityIsLimited() throws Exception {
        var request = mapper.readTree(body(60, 35000));
        var items = (com.fasterxml.jackson.databind.node.ArrayNode) request.path("items");
        items.add(items.get(0).deepCopy());
        assertThat(create(708, key(), mapper.writeValueAsString(request)).statusCode()).isEqualTo(400);
        ((com.fasterxml.jackson.databind.node.ObjectNode) items.get(0)).put("quantity", 2);
        ((com.fasterxml.jackson.databind.node.ObjectNode) items.get(1)).put("quantity", 3);
        var result = created(708, key(), mapper.writeValueAsString(request));
        assertThat(result.path("items").size()).isEqualTo(1);
        assertThat(result.path("items").get(0).path("quantity").asInt()).isEqualTo(5);
        assertThat(result.path("subtotal").asLong()).isEqualTo(175000);
    }
}
