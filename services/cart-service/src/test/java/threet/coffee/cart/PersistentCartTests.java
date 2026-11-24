package threet.coffee.cart;

import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PersistentCartTests {
    static final KeyPair keys;
    static final HttpServer upstream;
    static volatile int productStatus = 200;
    static volatile boolean available = true;
    static volatile int price = 25000;
    static {
        try {
            var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048); keys = generator.generateKeyPair();
            upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            upstream.createContext("/api/products/", exchange -> {
                String body = "{\"id\":1,\"name\":\"Coffee\",\"price\":" + price + ",\"available\":" + available + ",\"categoryName\":\"Coffee\",\"imageUrl\":null}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(productStatus, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
            });
            upstream.createContext("/api/orders/", exchange -> {
                byte[] bytes = "{\"id\":77,\"userId\":104,\"items\":[{\"productId\":1,\"quantity\":2,\"options\":\"less ice\"}]}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json"); exchange.sendResponseHeaders(200, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
            });
            upstream.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> "jdbc:h2:mem:persistentcart;MODE=MySQL;DB_CLOSE_DELAY=-1");
        r.add("app.security.jwt.public-key", () -> Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()));
        r.add("app.services.catalog-url", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
        r.add("app.services.order-url", () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
    }
    @AfterAll static void stop() { upstream.stop(0); }
    @BeforeEach void reset() { productStatus = 200; available = true; price = 25000; }
    @LocalServerPort int port;
    final HttpClient http = HttpClient.newHttpClient();
    final ObjectMapper mapper = new ObjectMapper();
    String token(long user) {
        return Jwts.builder().subject(String.valueOf(user)).expiration(Date.from(Instant.now().plusSeconds(300))).signWith(keys.getPrivate()).compact();
    }
    HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/cart" + path)).header("Content-Type", "application/json");
        if (token != null) req.header("Authorization", "Bearer " + token);
        req.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }
    JsonNode cart(long user) throws Exception {
        var response = send("GET", "", null, token(user));
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }
    void add(long user, int quantity, String options) throws Exception {
        assertThat(send("POST", "/items", "{\"productId\":1,\"quantity\":"+quantity+",\"options\":\""+options+"\",\"price\":1}", token(user)).statusCode()).isEqualTo(204);
    }
    @Test void authRejectsAnonymousForgedAndExpiredTokens() throws Exception {
        assertThat(send("GET", "", null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "", null, "eyJhbGciOiJub25lIn0.eyJzdWIiOiIxMDEifQ.").statusCode()).isEqualTo(401);
        String expired = Jwts.builder().subject("101").expiration(Date.from(Instant.now().minusSeconds(5))).signWith(keys.getPrivate()).compact();
        assertThat(send("GET", "", null, expired).statusCode()).isEqualTo(401);
    }
    @Test void persistsMergesAndUsesCatalogPriceWithAccountIsolation() throws Exception {
        add(101, 2, ""); add(101, 1, ""); add(101, 1, "less ice");
        var first = cart(101);
        assertThat(first.path("items").size()).isEqualTo(2);
        assertThat(first.path("subtotal").asLong()).isEqualTo(100000);
        assertThat(first.path("productCount").asInt()).isEqualTo(1);
        assertThat(cart(102).path("items").size()).isZero();
        long id = first.path("items").get(0).path("id").asLong();
        assertThat(send("PUT", "/items/"+id, "{\"quantity\":5}", token(102)).statusCode()).isEqualTo(404);
        assertThat(send("DELETE", "/items/"+id, null, token(102)).statusCode()).isEqualTo(404);
        assertThat(send("PUT", "/items/"+id, "{\"quantity\":5}", token(101)).statusCode()).isEqualTo(204);
        assertThat(cart(101).path("subtotal").asLong()).isEqualTo(150000);
        price = 30000;
        assertThat(cart(101).path("subtotal").asLong()).isEqualTo(180000);
        assertThat(send("DELETE", "/items/"+id, null, token(101)).statusCode()).isEqualTo(204);
        assertThat(cart(101).path("items").size()).isEqualTo(1);
        assertThat(send("DELETE", "", null, token(101)).statusCode()).isEqualTo(204);
        assertThat(cart(101).path("totalAmount").asLong()).isZero();
    }
    @Test void validatesLimitsAndUpstreamFailuresWithoutWritingRows() throws Exception {
        for (int quantity : new int[]{0, -1, 100}) assertThat(send("POST", "/items", "{\"productId\":1,\"quantity\":"+quantity+"}", token(103)).statusCode()).isEqualTo(400);
        available = false;
        assertThat(send("POST", "/items", "{\"productId\":1,\"quantity\":1}", token(103)).statusCode()).isEqualTo(409);
        productStatus = 500;
        assertThat(send("POST", "/items", "{\"productId\":1,\"quantity\":1}", token(103)).statusCode()).isEqualTo(503);
        productStatus = 200; available = true;
        assertThat(cart(103).path("items").size()).isZero();
        add(103, 99, "");
        assertThat(send("POST", "/items", "{\"productId\":1,\"quantity\":1}", token(103)).statusCode()).isEqualTo(409);
        assertThat(cart(103).path("items").get(0).path("quantity").asInt()).isEqualTo(99);
        available = false;
        assertThat(cart(103).path("items").get(0).path("available").asBoolean()).isFalse();
        assertThat(cart(103).path("subtotal").asLong()).isZero();
    }
    @Test void successfulOrderCleanupIsPartialAndIdempotent() throws Exception {
        add(104, 5, "less ice"); add(104, 1, "");
        assertThat(send("POST", "/consume", "{\"orderId\":77}", token(105)).statusCode()).isEqualTo(403);
        for (int i=0; i<2; i++) assertThat(send("POST", "/consume", "{\"orderId\":77}", token(104)).statusCode()).isEqualTo(204);
        var rows = cart(104).path("items");
        assertThat(rows.size()).isEqualTo(2);
        assertThat(rows.get(0).path("quantity").asInt()).isEqualTo(3);
        assertThat(rows.get(1).path("quantity").asInt()).isEqualTo(1);
    }
    @Test void concurrentAddsDoNotLoseQuantitiesOrCreateDuplicateRows() throws Exception {
        try (var executor = Executors.newFixedThreadPool(4)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i=0; i<4; i++) results.add(executor.submit(() -> send("POST", "/items", "{\"productId\":1,\"quantity\":1}", token(106)).statusCode()));
            for (var result : results) assertThat(result.get()).isEqualTo(204);
        }
        var rows = cart(106).path("items");
        assertThat(rows.size()).isEqualTo(1); assertThat(rows.get(0).path("quantity").asInt()).isEqualTo(4);
    }
}
