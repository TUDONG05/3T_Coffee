package threet.coffee.order.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.order.exception.OrderExceptions.OrderConflictException;

@Component
public class CatalogClient {
    public record ProductSnapshot(long id, String name, long price, String image, String category) {}
    private final String baseUrl;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper mapper = new ObjectMapper();

    public CatalogClient(@Value("${app.services.catalog-url:http://localhost:8082}") String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public ProductSnapshot availableProduct(long id) {
        try {
            var request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/products/" + id))
                    .timeout(Duration.ofSeconds(4)).GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) throw new OrderConflictException("Món đã bị xóa. Vui lòng kiểm tra lại giỏ hàng.");
            if (response.statusCode() != 200) throw new IllegalStateException("Catalog unavailable");
            var product = mapper.readTree(response.body());
            if (product.path("id").asLong() != id || !product.path("price").isIntegralNumber()
                    || product.path("price").asLong() <= 0 || product.path("name").asText().isBlank()
                    || !product.path("available").isBoolean()) throw new IllegalStateException("Invalid catalog response");
            if (!product.path("available").asBoolean()) throw new OrderConflictException("Món đã ngừng phục vụ. Vui lòng kiểm tra lại giỏ hàng.");
            return new ProductSnapshot(id, product.path("name").asText(), product.path("price").asLong(),
                    product.path("imageUrl").isTextual() ? product.path("imageUrl").asText() : null,
                    product.path("categoryName").isTextual() ? product.path("categoryName").asText() : null);
        } catch (OrderConflictException ex) { throw ex; }
        catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa kiểm tra được thông tin món. Vui lòng thử lại sau.");
        }
    }
}
