package threet.coffee.chatbot.admin;

import io.jsonwebtoken.Jwts;
import java.net.URI;
import java.net.http.*;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AdminChatHttpTest {
    private static final KeyPair KEYS = keys();
    @LocalServerPort int port;
    @MockitoBean GeminiAdminChatClient client;
    private final HttpClient http = HttpClient.newHttpClient();

    // A static key keeps the test independent of any identity service being reachable.
    @DynamicPropertySource static void jwt(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.public-key", () -> Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded()));
    }

    private static KeyPair keys() {
        try { var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048); return generator.generateKeyPair(); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    private static String token(String role) {
        return Jwts.builder().subject("7").claim("name", "Test").claim("email", "t@example.com").claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 3_600_000)).signWith(KEYS.getPrivate()).compact();
    }
    private int post(String authorization) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/admin/chat/messages"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"Đơn hôm nay?\",\"history\":[]}"));
        if (authorization != null) request.header("Authorization", authorization);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test void onlyAdminsReachTheModel() throws Exception {
        assertThat(post(null)).isEqualTo(401);
        assertThat(post("Bearer not-a-real-token")).isEqualTo(401);
        assertThat(post("Bearer " + token("USER"))).isEqualTo(403);
        verifyNoInteractions(client);
    }

    @Test void adminTokenIsForwardedToTheToolsAndAnswered() throws Exception {
        String admin = "Bearer " + token("ADMIN");
        when(client.generate(anyString(), anyList(), eq(admin))).thenReturn(new GeminiAdminChatClient.Result("Có 2 đơn.", List.of("list_orders")));
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/admin/chat/messages"))
                .header("Content-Type", "application/json").header("Authorization", admin)
                .POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"Đơn hôm nay?\",\"history\":[]}")).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Có 2 đơn.").contains("list_orders");
    }
}
