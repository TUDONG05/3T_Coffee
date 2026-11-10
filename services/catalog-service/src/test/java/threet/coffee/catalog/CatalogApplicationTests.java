package threet.coffee.catalog;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.stream.Collectors;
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
class CatalogApplicationTests {
    @LocalServerPort int port;

    @Autowired CategoryRepository categoryRepo;
    @Autowired ProductRepository productRepo;

    record Response(int status, String body) {}

    @Test
    void healthIsPublicForContainerProbes() throws Exception {
        Response response = get("/actuator/health", null);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void readinessIncludesDatabase() throws Exception {
        Response response = get("/actuator/health/readiness", null);
        assertThat(response.status()).isEqualTo(200);
    }

    @Test
    void publicCatalogEndpointsAreAccessible() throws Exception {
        Response catRes = get("/api/categories", null);
        assertThat(catRes.status()).isEqualTo(200);

        Response prodRes = get("/api/products", null);
        assertThat(prodRes.status()).isEqualTo(200);
    }

    @Test
    void adminEndpointsRequireAdminRole() throws Exception {
        // Without token -> 401/403
        Response noAuthCat = post("/api/categories", "{\"name\":\"Test\"}", null);
        assertThat(noAuthCat.status()).isIn(401, 403);

        Response noAuthProd = post("/api/products", "{\"name\":\"Test\"}", null);
        assertThat(noAuthProd.status()).isIn(401, 403);

        // Customer token -> 403
        String customerToken = createTestToken(10L, "CUSTOMER", "Nguyễn Văn A");
        Response customerCat = post("/api/categories", "{\"name\":\"Test\"}", customerToken);
        assertThat(customerCat.status()).isEqualTo(403);
    }

    @Test
    void adminCanManageCategoriesAndProducts() throws Exception {
        String adminToken = createTestToken(1L, "ADMIN", "Quản trị viên");

        // 1. Create Category
        Response createCatRes = post("/api/categories", "{\"name\":\"Cà Phê Pha Máy\",\"displayOrder\":10}", adminToken);
        assertThat(createCatRes.status()).isEqualTo(201);
        assertThat(createCatRes.body()).contains("Cà Phê Pha Máy");

        Category savedCat = categoryRepo.findAll().stream()
                .filter(c -> c.getName().equals("Cà Phê Pha Máy"))
                .findFirst().orElseThrow();

        // 2. Create Product in that Category
        String productJson = String.format("""
            {
                "categoryId": %d,
                "name": "Espresso Đậm Đà",
                "price": 35000,
                "description": "Espresso nguyên chất pha máy",
                "available": true
            }
            """, savedCat.getId());
        Response createProdRes = post("/api/products", productJson, adminToken);
        assertThat(createProdRes.status()).isEqualTo(201);
        assertThat(createProdRes.body()).contains("Espresso Đậm Đà");

        Product savedProd = productRepo.findAll().stream()
                .filter(p -> p.getName().equals("Espresso Đậm Đà"))
                .findFirst().orElseThrow();

        // 3. Get product details (public)
        Response getProdRes = get("/api/products/" + savedProd.getId(), null);
        assertThat(getProdRes.status()).isEqualTo(200);
        assertThat(getProdRes.body()).contains("Espresso Đậm Đà");

        // 4. Customer can add review
        String customerToken = createTestToken(20L, "CUSTOMER", "Khách Uống Cà Phê");
        String reviewJson = String.format("""
            {
                "productId": %d,
                "rating": 5,
                "comment": "Cà phê rất đậm vị và thơm ngon!"
            }
            """, savedProd.getId());
        Response reviewRes = post("/api/reviews", reviewJson, customerToken);
        assertThat(reviewRes.status()).isEqualTo(201);
        assertThat(reviewRes.body()).contains("Cà phê rất đậm vị");

        // 5. Get review summary
        Response summaryRes = get("/api/reviews/product/" + savedProd.getId() + "/summary", null);
        assertThat(summaryRes.status()).isEqualTo(200);
        assertThat(summaryRes.body()).contains("\"totalReviews\":1");
    }

    @Test
    void managementDetailsAreNotPublic() throws Exception {
        Response response = get("/actuator/env", null);
        assertThat(response.status()).isIn(401, 403);
    }

    private String createTestToken(long userId, String role, String name) {
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"" + userId + "\",\"roles\":[\"" + role + "\"],\"name\":\"" + name + "\"}").getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".";
    }

    private Response get(String path, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        conn.setRequestMethod("GET");
        if (token != null) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        int status = conn.getResponseCode();
        InputStream is = (status >= 200 && status < 400) ? conn.getInputStream() : conn.getErrorStream();
        String body = "";
        if (is != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                body = reader.lines().collect(Collectors.joining("\n"));
            }
        }
        return new Response(status, body);
    }

    private Response post(String path, String json, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        if (token != null) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(json.getBytes(StandardCharsets.UTF_8));
        }
        int status = conn.getResponseCode();
        InputStream is = (status >= 200 && status < 400) ? conn.getInputStream() : conn.getErrorStream();
        String body = "";
        if (is != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                body = reader.lines().collect(Collectors.joining("\n"));
            }
        }
        return new Response(status, body);
    }
}
