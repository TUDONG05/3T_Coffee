package threet.coffee.catalog;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;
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
import threet.coffee.catalog.repository.ReviewRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CatalogApplicationTests {
    @LocalServerPort int port;

    @Autowired CategoryRepository categoryRepo;
    @Autowired ProductRepository productRepo;
    @Autowired ReviewRepository reviewRepo;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @MockitoBean OrderClient orderClient;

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
        when(orderClient.completedOrderIds(20L, savedProd.getId())).thenReturn(List.of(401L));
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

    @Test
    void onlyCustomersWhoReceivedTheProductCanReviewIt() throws Exception {
        Category category = categoryRepo.save(new Category("Trà Test", "tra-test", 1));
        Product product = productRepo.save(new Product(category, "Trà Đào Test", "tra-dao-test", "Mô tả", 25000, null, true, 1));
        String buyer = createTestToken(31L, "CUSTOMER", "Người đã mua");
        String stranger = createTestToken(32L, "CUSTOMER", "Người chưa mua");
        when(orderClient.completedOrderIds(31L, product.getId())).thenReturn(List.of(501L));
        when(orderClient.completedOrderIds(32L, product.getId())).thenReturn(List.of());
        String body = String.format("{\"productId\": %d, \"rating\": 4, \"comment\": \"Ngon\"}", product.getId());

        assertThat(get("/api/reviews/eligibility/" + product.getId(), buyer).body()).contains("\"canReview\":true");
        assertThat(get("/api/reviews/eligibility/" + product.getId(), stranger).body()).contains("\"canReview\":false");
        assertThat(get("/api/reviews/eligibility/" + product.getId(), null).status()).isIn(401, 403);

        Response denied = post("/api/reviews", body, stranger);
        assertThat(denied.status()).isEqualTo(403);
        assertThat(denied.body()).contains("đã mua");
        assertThat(post("/api/reviews", body, buyer).status()).isEqualTo(201);
        // the only purchase has been reviewed, so a second review is refused
        assertThat(get("/api/reviews/eligibility/" + product.getId(), buyer).body()).contains("\"canReview\":false");
        assertThat(post("/api/reviews", body, buyer).status()).isEqualTo(403);
        assertThat(get("/api/reviews/product/" + product.getId() + "/summary", null).body()).contains("\"totalReviews\":1");
    }

    @Test
    void eachPurchaseGetsOneReviewThatCanBeEditedForSevenDays() throws Exception {
        Category category = categoryRepo.save(new Category("Cà Phê Test", "ca-phe-test", 2));
        Product product = productRepo.save(new Product(category, "Cà Phê Test", "ca-phe-test-1", "Mô tả", 29000, null, true, 1));
        String buyer = createTestToken(41L, "CUSTOMER", "Khách hai lần");
        String other = createTestToken(42L, "CUSTOMER", "Khách khác");
        when(orderClient.completedOrderIds(41L, product.getId())).thenReturn(List.of(601L, 602L));
        String body = String.format("{\"productId\": %d, \"rating\": 5, \"comment\": \"Ngon\"}", product.getId());

        assertThat(post("/api/reviews", body, buyer).status()).isEqualTo(201);
        assertThat(post("/api/reviews", body, buyer).status()).isEqualTo(201);
        assertThat(post("/api/reviews", body, buyer).status()).isEqualTo(403);

        long reviewId = reviewRepo.findByProductIdOrderByCreatedAtDesc(product.getId()).get(0).getId();
        String edit = "{\"rating\": 3, \"comment\": \"Tạm được\"}";
        assertThat(send("PUT", "/api/reviews/" + reviewId, edit, other).status()).isEqualTo(403);
        Response edited = send("PUT", "/api/reviews/" + reviewId, edit, buyer);
        assertThat(edited.status()).isEqualTo(200);
        assertThat(edited.body()).contains("Tạm được").contains("\"updatedAt\":\"");

        jdbc.update("UPDATE reviews SET created_at = ? WHERE id = ?", java.time.LocalDateTime.now().minusDays(8), reviewId);
        Response expired = send("PUT", "/api/reviews/" + reviewId, edit, buyer);
        assertThat(expired.status()).isEqualTo(403);
        assertThat(expired.body()).contains("7 ngày");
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
        return send("POST", path, json, token);
    }

    private Response send(String method, String path, String json, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        conn.setRequestMethod(method);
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
