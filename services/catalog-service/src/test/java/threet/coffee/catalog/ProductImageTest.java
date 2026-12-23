package threet.coffee.catalog;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.imageio.ImageIO;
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
class ProductImageTest {
    @LocalServerPort int port;
    @Autowired CategoryRepository categories;
    @Autowired ProductRepository products;
    @MockitoBean OrderClient orderClient;

    record Response(int status, String type, byte[] body) {
        String text() { return new String(body, StandardCharsets.UTF_8); }
    }

    private static String token(String role) {
        var base64 = Base64.getUrlEncoder().withoutPadding();
        return base64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + base64.encodeToString(("{\"sub\":\"1\",\"roles\":[\"" + role + "\"],\"name\":\"T\"}").getBytes(StandardCharsets.UTF_8)) + ".";
    }

    private static byte[] png() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private Product newProduct(String name) {
        Category category = categories.save(new Category("Danh mục " + name, "dm-" + name.toLowerCase().replace(' ', '-'), 1));
        return products.save(new Product(category, name, name.toLowerCase().replace(' ', '-'), "mô tả", 30000, null, true, 1));
    }

    private Response call(String method, String path, String token, String contentType, byte[] body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        conn.setRequestMethod(method);
        if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
        if (contentType != null) conn.setRequestProperty("Content-Type", contentType);
        if (body != null) { conn.setDoOutput(true); try (OutputStream out = conn.getOutputStream()) { out.write(body); } }
        int status = conn.getResponseCode();
        InputStream in = status < 400 ? conn.getInputStream() : conn.getErrorStream();
        return new Response(status, conn.getContentType(), in == null ? new byte[0] : in.readAllBytes());
    }

    private Response upload(long id, String token, byte[] file) throws Exception {
        String boundary = "----test";
        var out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\nContent-Type: image/png\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(file);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return call("PUT", "/api/products/" + id + "/image", token, "multipart/form-data; boundary=" + boundary, out.toByteArray());
    }

    @Test void adminUploadIsStoredPointedToAndServedPublicly() throws Exception {
        Product product = newProduct("Upload Ok");
        byte[] image = png();
        var response = upload(product.getId(), token("ADMIN"), image);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.text()).contains("/api/products/" + product.getId() + "/image?v=");
        assertThat(products.findById(product.getId()).orElseThrow().getImageUrl()).startsWith("/api/products/" + product.getId() + "/image?v=");

        var served = call("GET", "/api/products/" + product.getId() + "/image?v=1", null, null, null);
        assertThat(served.status()).isEqualTo(200);
        assertThat(served.type()).isEqualTo("image/png");
        assertThat(served.body()).isEqualTo(image);
    }

    @Test void onlyAdminsMayUploadAndOnlyRealImagesAreAccepted() throws Exception {
        Product product = newProduct("Upload Guard");
        assertThat(upload(product.getId(), null, png()).status()).isIn(401, 403);
        assertThat(upload(product.getId(), token("CUSTOMER"), png()).status()).isEqualTo(403);
        assertThat(upload(product.getId(), token("ADMIN"), "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8)).status()).isEqualTo(400);
        assertThat(upload(product.getId(), token("ADMIN"), new byte[2 * 1024 * 1024 + 1]).status()).isIn(400, 413);
        assertThat(upload(999_999L, token("ADMIN"), png()).status()).isEqualTo(404);
        assertThat(products.findById(product.getId()).orElseThrow().getImageUrl()).isNull();
        assertThat(call("GET", "/api/products/" + product.getId() + "/image", null, null, null).status()).isEqualTo(404);
    }

    @Test void switchingToAnExternalUrlDropsTheUploadedImage() throws Exception {
        Product product = newProduct("Upload Replace");
        assertThat(upload(product.getId(), token("ADMIN"), png()).status()).isEqualTo(200);
        String body = "{\"categoryId\":" + product.getCategory().getId() + ",\"name\":\"Upload Replace\",\"price\":30000,"
                + "\"imageUrl\":\"https://example.com/a.jpg\"}";
        var updated = call("PUT", "/api/products/" + product.getId(), token("ADMIN"), "application/json", body.getBytes(StandardCharsets.UTF_8));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(call("GET", "/api/products/" + product.getId() + "/image", null, null, null).status()).isEqualTo(404);
    }

    @Test void removingAnUploadClearsTheProductImage() throws Exception {
        Product product = newProduct("Upload Remove");
        assertThat(upload(product.getId(), token("ADMIN"), png()).status()).isEqualTo(200);
        assertThat(call("DELETE", "/api/products/" + product.getId() + "/image", token("ADMIN"), null, null).status()).isEqualTo(204);
        assertThat(products.findById(product.getId()).orElseThrow().getImageUrl()).isNull();
    }
}
