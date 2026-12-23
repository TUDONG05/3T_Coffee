package threet.coffee.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import threet.coffee.order.entity.Order;
import threet.coffee.order.entity.OrderItem;
import threet.coffee.order.repository.OrderRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PurchaseLookupTests {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.public-key", OrderTestTokens::publicKey);
        registry.add("app.services.catalog-url", OrderTestCatalog::url);
        registry.add("app.services.payment-url", OrderTestPayment::url);
        registry.add("app.internal.webhook-secret", () -> OrderTestPayment.TEST_SECRET);
    }

    @LocalServerPort int port;
    @Autowired OrderRepository orders;
    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void onlyCompletedOrdersCountAsPurchases() throws Exception {
        long buyer = 9001L;
        long completed = saveOrder(buyer, "COMPLETED", 701L);
        saveOrder(buyer, "PENDING", 702L);
        saveOrder(buyer, "CANCELLED", 703L);

        long second = saveOrder(buyer, "COMPLETED", 701L);
        assertThat(purchased(buyer, 701L, true)).isEqualTo("{\"orderIds\":[" + completed + "," + second + "]}");
        assertThat(purchased(buyer, 702L, true)).isEqualTo("{\"orderIds\":[]}");
        assertThat(purchased(buyer, 703L, true)).isEqualTo("{\"orderIds\":[]}");
        assertThat(purchased(9002L, 701L, true)).isEqualTo("{\"orderIds\":[]}");
    }

    @Test
    void lookupRequiresTheInternalSecret() throws Exception {
        assertThat(status(1L, 1L, null)).isEqualTo(403);
        assertThat(status(1L, 1L, "wrong-secret")).isEqualTo(403);
        assertThat(status(1L, 1L, OrderTestPayment.TEST_SECRET)).isEqualTo(200);
    }

    private long saveOrder(long userId, String status, long productId) {
        Order order = new Order(null, "PL" + UUID.randomUUID().toString().substring(0, 10), userId, "Khách", "0900000000",
                "Địa chỉ", null, "COD", "UNPAID", status, 25000L, 15000L, 40000L, new ArrayList<>(),
                Instant.now(), Instant.now());
        order.addItem(new OrderItem(null, order, productId, "Món " + productId, null, "Cà phê", 25000L, 1, 25000L, null));
        return orders.save(order).getId();
    }

    private String purchased(long userId, long productId, boolean withSecret) throws Exception {
        return send(userId, productId, withSecret ? OrderTestPayment.TEST_SECRET : null).body();
    }

    private int status(long userId, long productId, String secret) throws Exception {
        return send(userId, productId, secret).statusCode();
    }

    private HttpResponse<String> send(long userId, long productId, String secret) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                + "/api/orders/internal/purchases?userId=" + userId + "&productId=" + productId)).GET();
        if (secret != null) request.header("X-Internal-Secret", secret);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
