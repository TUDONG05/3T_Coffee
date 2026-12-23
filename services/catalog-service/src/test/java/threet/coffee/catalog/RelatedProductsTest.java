package threet.coffee.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import threet.coffee.catalog.client.OrderClient;
import threet.coffee.catalog.entity.Category;
import threet.coffee.catalog.entity.Product;
import threet.coffee.catalog.repository.CategoryRepository;
import threet.coffee.catalog.repository.ProductRepository;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RelatedProductsTest {
    @LocalServerPort int port;
    @Autowired CategoryRepository categories;
    @Autowired ProductRepository products;
    @MockitoBean OrderClient orderClient;

    private Product product(Category category, String name, boolean available, int order) {
        return products.save(new Product(category, name, name.toLowerCase().replace(' ', '-'), "mô tả", 30000, null, available, order));
    }

    private record Reply(int status, String body) {}

    private Reply get(String path) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        int status = conn.getResponseCode();
        var in = status < 400 ? conn.getInputStream() : conn.getErrorStream();
        return new Reply(status, in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
    }

    private List<String> names(String body) throws Exception {
        List<String> names = new ArrayList<>();
        for (JsonNode node : new ObjectMapper().readTree(body)) names.add(node.path("name").asText());
        return names;
    }

    @Test void returnsOtherAvailableProductsOfTheSameCategoryInMenuOrder() throws Exception {
        Category tea = categories.save(new Category("Trà liên quan", "tra-lien-quan", 90));
        Category coffee = categories.save(new Category("Cà phê liên quan", "ca-phe-lien-quan", 91));
        Product self = product(tea, "Rel Trà A", true, 1);
        product(tea, "Rel Trà C", true, 3);
        product(tea, "Rel Trà B", true, 2);
        product(tea, "Rel Trà Tắt", false, 4);
        product(coffee, "Rel Cà phê", true, 1);

        var reply = get("/api/products/" + self.getId() + "/related");
        assertThat(reply.status()).isEqualTo(200);
        assertThat(names(reply.body())).containsExactly("Rel Trà B", "Rel Trà C");

        assertThat(names(get("/api/products/" + self.getId() + "/related?limit=1").body())).containsExactly("Rel Trà B");
        assertThat(names(get("/api/products/" + self.getId() + "/related?limit=0").body())).hasSize(1);
    }

    @Test void unknownProductIs404AndACategoryOfOneHasNoRelatedItems() throws Exception {
        assertThat(get("/api/products/999999/related").status()).isEqualTo(404);
        Category lone = categories.save(new Category("Một món", "mot-mon-lien-quan", 92));
        Product only = product(lone, "Rel Đơn độc", true, 1);
        var reply = get("/api/products/" + only.getId() + "/related");
        assertThat(reply.status()).isEqualTo(200);
        assertThat(names(reply.body())).isEmpty();
    }
}
