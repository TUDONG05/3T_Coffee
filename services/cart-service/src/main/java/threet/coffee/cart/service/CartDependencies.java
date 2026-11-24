package threet.coffee.cart.service;

import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Component
public class CartDependencies {
    private final String catalog;
    private final String orders;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    public CartDependencies(@Value("${app.services.catalog-url:http://localhost:8082}") String catalog,
                            @Value("${app.services.order-url:http://localhost:8084}") String orders) {
        this.catalog = catalog; this.orders = orders;
    }
    public JsonNode product(long id) { return get(catalog + "/api/products/" + id, null); }
    public JsonNode order(long id, String bearer) { return get(orders + "/api/orders/" + id, bearer); }
    private JsonNode get(String url, String bearer) {
        try {
            var builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(4)).GET();
            if (bearer != null) builder.header("Authorization", bearer);
            var response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm hoặc đơn hàng.");
            if (response.statusCode() == 401 || response.statusCode() == 403) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền truy cập đơn hàng.");
            if (response.statusCode() != 200) throw new IllegalStateException("Upstream unavailable");
            return mapper.readTree(response.body());
        } catch (ResponseStatusException e) { throw e; }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ đang bận, vui lòng thử lại."); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kiểm tra sản phẩm hoặc đơn hàng, vui lòng thử lại."); }
    }
}
