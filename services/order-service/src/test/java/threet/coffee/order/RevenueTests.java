package threet.coffee.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import threet.coffee.order.entity.Order;
import threet.coffee.order.repository.OrderRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RevenueTests {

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
    private final ObjectMapper mapper = new ObjectMapper();
    private final List<Order> fixtures = new ArrayList<>();
    private final String admin = OrderTestTokens.token(999, "admin@test.local", "ADMIN");

    @AfterEach void cleanup() { orders.deleteAll(fixtures); }

    @Test
    void countsOnlyPaidOrdersThatAreNotCancelled() throws Exception {
        seed("REV-PAID-DONE", "COMPLETED", "PAID", 25_000, "2020-03-10T03:00:00Z");
        seed("REV-PAID-PREPARING", "PREPARING", "PAID", 40_000, "2020-03-10T04:00:00Z");
        seed("REV-COD-DONE", "COMPLETED", "UNPAID", 99_000, "2020-03-10T05:00:00Z");
        seed("REV-UNPAID", "PENDING", "UNPAID", 30_000, "2020-03-10T06:00:00Z");
        seed("REV-PAID-CANCELLED", "CANCELLED", "PAID", 70_000, "2020-03-10T07:00:00Z");

        JsonNode body = revenue("from=2020-03-10&to=2020-03-10", admin);
        assertThat(body.path("revenue").asLong()).isEqualTo(65_000);
        assertThat(body.path("paidOrders").asInt()).isEqualTo(2);
        assertThat(body.path("totalOrders").asInt()).isEqualTo(5);
        assertThat(body.path("from").asText()).isEqualTo("2020-03-10");
        assertThat(body.path("timezone").asText()).isEqualTo("Asia/Ho_Chi_Minh");
    }

    @Test
    void dayBoundariesFollowTheShopTimezone() throws Exception {
        // 16:59 UTC on the 9th is 23:59 on the 9th in Vietnam; 17:00 UTC is 00:00 on the 10th.
        seed("REV-LATE-9TH", "COMPLETED", "PAID", 10_000, "2020-04-09T16:59:00Z");
        seed("REV-EARLY-10TH", "COMPLETED", "PAID", 20_000, "2020-04-09T17:00:00Z");
        seed("REV-LATE-10TH", "COMPLETED", "PAID", 30_000, "2020-04-10T16:59:00Z");
        seed("REV-EARLY-11TH", "COMPLETED", "PAID", 40_000, "2020-04-10T17:00:00Z");

        assertThat(revenue("from=2020-04-10&to=2020-04-10", admin).path("revenue").asLong()).isEqualTo(50_000);
        assertThat(revenue("from=2020-04-09&to=2020-04-11", admin).path("revenue").asLong()).isEqualTo(100_000);
    }

    @Test
    void anEmptyRangeIsZeroAndInvalidRangesAreRejected() throws Exception {
        JsonNode empty = revenue("from=2019-01-01&to=2019-01-31", admin);
        assertThat(empty.path("revenue").asLong()).isZero();
        assertThat(empty.path("totalOrders").asInt()).isZero();

        assertThat(revenueStatus("from=2020-05-02&to=2020-05-01", admin)).isEqualTo(400);
        assertThat(revenueStatus("from=2018-01-01&to=2020-01-01", admin)).isEqualTo(400);
        assertThat(revenueStatus("from=not-a-date", admin)).isEqualTo(400);
    }

    @Test
    void onlyAdminsMayReadRevenue() throws Exception {
        assertThat(revenueStatus("", null)).isEqualTo(401);
        assertThat(revenueStatus("", OrderTestTokens.token(5, "user@test.local", "CUSTOMER"))).isEqualTo(403);
        assertThat(revenueStatus("", admin)).isEqualTo(200);
    }

    private void seed(String code, String status, String paymentStatus, long total, String createdAt) {
        var order = new Order();
        order.setUserId(8001L); order.setOrderCode(code); order.setStatus(status); order.setPaymentStatus(paymentStatus);
        order.setCustomerName("Revenue Customer"); order.setCustomerPhone("0348901578");
        order.setShippingAddress("Revenue Address"); order.setPaymentMethod("COD");
        order.setSubtotal(total); order.setShippingFee(0L); order.setTotalAmount(total);
        order.setCreatedAt(Instant.parse(createdAt));
        fixtures.add(orders.save(order));
    }

    private HttpResponse<String> get(String query, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/orders/admin/revenue?" + query)).GET();
        if (token != null) request.header("Authorization", "Bearer " + token);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private int revenueStatus(String query, String token) throws Exception { return get(query, token).statusCode(); }

    private JsonNode revenue(String query, String token) throws Exception {
        var response = get(query, token);
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }
}
