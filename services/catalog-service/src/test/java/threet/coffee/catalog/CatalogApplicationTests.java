package threet.coffee.catalog;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CatalogApplicationTests {
    @LocalServerPort int port;

    record Response(int status, String body) {}

    @Test
    void healthIsPublicForContainerProbes() throws Exception {
        Response response = get("/actuator/health");
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void readinessIncludesDatabase() throws Exception {
        Response response = get("/actuator/health/readiness");
        assertThat(response.status()).isEqualTo(200);
    }

    @Test
    void publicCatalogEndpointsAreAccessible() throws Exception {
        Response catRes = get("/api/categories");
        assertThat(catRes.status()).isEqualTo(200);

        Response prodRes = get("/api/products");
        assertThat(prodRes.status()).isEqualTo(200);
    }

    @Test
    void reservedBusinessApiIsClosedUntilAuthorizationIsImplemented() throws Exception {
        Response getRes = get("/api/catalog/reserved");
        assertThat(getRes.status()).isEqualTo(403);

        Response postRes = post("/api/catalog/reserved", "{}");
        assertThat(postRes.status()).isEqualTo(403);
    }

    @Test
    void managementDetailsAreNotPublic() throws Exception {
        Response response = get("/actuator/env");
        assertThat(response.status()).isEqualTo(403);
    }

    private Response get(String path) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        conn.setRequestMethod("GET");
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

    private Response post(String path, String json) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create("http://localhost:" + port + path).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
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
