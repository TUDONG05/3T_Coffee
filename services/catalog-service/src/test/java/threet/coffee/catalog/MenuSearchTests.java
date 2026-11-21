package threet.coffee.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import threet.coffee.catalog.entity.Category;
import threet.coffee.catalog.entity.Product;
import threet.coffee.catalog.repository.CategoryRepository;
import threet.coffee.catalog.repository.ProductRepository;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class MenuSearchTests {
    @LocalServerPort int port;
    @Autowired CategoryRepository categories;
    @Autowired ProductRepository products;
    final HttpClient client = HttpClient.newHttpClient();
    final ObjectMapper mapper = new ObjectMapper();
    final List<Product> fixtures = new ArrayList<>();
    Category category;

    @BeforeEach void seed() {
        category = categories.save(new Category("Search tests", "search-" + UUID.randomUUID(), 100));
        add("Coffee 100%", "Arabica", true);
        add("Tea_cool", null, true);
        add("Back\\slash", "Mint!", true);
        add("Plain Coffee", "Fresh mint", true);
        add("Unavailable%", "Hidden", false);
    }
    void add(String name, String description, boolean available) {
        fixtures.add(products.save(new Product(category, name, "test-" + UUID.randomUUID(), description,
                10000, null, available, 0)));
    }
    @AfterEach void cleanup() {
        products.deleteAll(fixtures);
        categories.delete(category);
    }
    JsonNode search(String query, String sort, int page, int size) throws Exception {
        String path = "/api/products?category=" + category.getSlug() + "&q="
                + URLEncoder.encode(query, StandardCharsets.UTF_8) + "&sort=" + sort + "&page=" + page + "&size=" + size;
        var response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }
    @Test void specialCharactersAreLiteralInNamesAndDescriptions() throws Exception {
        String[][] cases = {{"%", "Coffee 100%"}, {"_", "Tea_cool"}, {"\\", "Back\\slash"}, {"!", "Back\\slash"}};
        for (String[] entry : cases) {
            var result = search(entry[0], "default", 0, 12);
            assertThat(result.path("totalElements").asInt()).as(entry[0]).isEqualTo(1);
            assertThat(result.path("content").get(0).path("name").asText()).isEqualTo(entry[1]);
        }
    }
    @Test void searchTrimsWhitespaceIgnoresCaseAndFiltersUnavailableProducts() throws Exception {
        assertThat(search("  CoFfEe  ", "default", 0, 12).path("totalElements").asInt()).isEqualTo(2);
        assertThat(search("mint", "default", 0, 12).path("totalElements").asInt()).isEqualTo(2);
        assertThat(search("Unavailable", "default", 0, 12).path("totalElements").asInt()).isZero();
        assertThat(search("no-such-product", "default", 0, 12).path("content").size()).isZero();
        assertThat(search("   ", "default", 0, 12).path("totalElements").asInt()).isEqualTo(4);
    }
    @Test void equalPricesHaveStablePaginationWithoutDuplicateProducts() throws Exception {
        for (String sort : new String[]{"price-asc", "price-desc"}) {
            List<Long> ids = new ArrayList<>();
            for (int page = 0; page < 2; page++) {
                var result = search("", sort, page, 2);
                assertThat(result.path("totalPages").asInt()).isEqualTo(2);
                assertThat(result.path("totalElements").asInt()).isEqualTo(4);
                for (JsonNode product : result.path("content")) ids.add(product.path("id").asLong());
            }
            assertThat(ids).containsExactlyElementsOf(fixtures.stream().filter(Product::isAvailable).map(Product::getId).toList());
        }
    }
    @Test void categoryFilteringDoesNotLeakOtherCategoriesAndSortsNames() throws Exception {
        var other = categories.save(new Category("Other", "other-" + UUID.randomUUID(), 101));
        var outside = products.save(new Product(other, "Coffee 100%", "outside-" + UUID.randomUUID(), null, 10000, null, true, 0));
        try {
            assertThat(search("%", "default", 0, 12).path("totalElements").asInt()).isEqualTo(1);
            var result = search("", "name-asc", 0, 12);
            List<String> names = new ArrayList<>();
            for (JsonNode product : result.path("content")) names.add(product.path("name").asText());
            assertThat(names).containsExactly("Back\\slash", "Coffee 100%", "Plain Coffee", "Tea_cool");
        } finally { products.delete(outside); categories.delete(other); }
    }
}
