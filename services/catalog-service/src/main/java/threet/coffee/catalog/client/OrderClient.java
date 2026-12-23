package threet.coffee.catalog.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Asks order-service whether a customer has completed orders containing a product. */
@Component
public class OrderClient {

    private static final String SECRET_HEADER = "X-Internal-Secret";

    private final String baseUrl;
    private final String internalSecret;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public OrderClient(@Value("${app.services.order-url:http://localhost:8084}") String baseUrl,
                       @Value("${app.internal.webhook-secret:}") String internalSecret) {
        this.baseUrl = baseUrl;
        this.internalSecret = internalSecret == null ? "" : internalSecret.trim();
    }

    public List<Long> completedOrderIds(long userId, long productId) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(
                            baseUrl + "/api/orders/internal/purchases?userId=" + userId + "&productId=" + productId))
                    .timeout(Duration.ofSeconds(4))
                    .header(SECRET_HEADER, internalSecret)
                    .GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("Order service unavailable");
            List<Long> ids = new ArrayList<>();
            mapper.readTree(response.body()).path("orderIds").forEach(id -> ids.add(id.asLong()));
            return ids;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa kiểm tra được lịch sử mua hàng. Vui lòng thử lại sau.");
        }
    }
}
