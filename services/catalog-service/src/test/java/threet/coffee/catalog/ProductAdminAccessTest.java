package threet.coffee.catalog;

import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import threet.coffee.catalog.client.OrderClient;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ProductAdminAccessTest {
    @LocalServerPort int port;
    @MockitoBean OrderClient orderClient;

    private static String token(String role) {
        var base64 = Base64.getUrlEncoder().withoutPadding();
        return base64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + base64.encodeToString(("{\"sub\":\"1\",\"roles\":[\"" + role + "\"],\"name\":\"T\"}").getBytes(StandardCharsets.UTF_8)) + ".";
    }

    private int get(String path, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
        return conn.getResponseCode();
    }

    @Test void adminProductListIsNotPublic() throws Exception {
        assertThat(get("/api/products/admin", null)).isIn(401, 403);
        assertThat(get("/api/products/admin?available=false", token("CUSTOMER"))).isEqualTo(403);
        assertThat(get("/api/products/admin", token("ADMIN"))).isEqualTo(200);
    }

    @Test void publicProductEndpointsStayPublic() throws Exception {
        assertThat(get("/api/products", null)).isEqualTo(200);
        assertThat(get("/api/products/slug/does-not-exist", null)).isEqualTo(404);
        assertThat(get("/api/products/999999", null)).isEqualTo(404);
    }
}
