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
import threet.coffee.chatbot.chat.ChatCatalogClient;
import threet.coffee.chatbot.knowledge.KnowledgeService;
import threet.coffee.chatbot.rag.ChatGenerationGateway;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AdminChatHttpTest {
    private static final KeyPair KEYS = keys();
    @LocalServerPort int port;
    @MockitoBean GeminiAdminChatClient client;
    @MockitoBean KnowledgeService knowledge;
    @MockitoBean ChatCatalogClient catalog;
    @MockitoBean ChatGenerationGateway customerGeneration;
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
    private HttpResponse<String> post(String path, String authorization) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"Đơn hôm nay?\",\"history\":[]}"));
        if (authorization != null) request.header("Authorization", authorization);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test void adminTokenOnTheSharedChatEndpointReachesTheToolAssistant() throws Exception {
        String admin = "Bearer " + token("ADMIN");
        when(client.generate(anyString(), anyList(), eq(admin))).thenReturn(new GeminiAdminChatClient.Result("Có 2 đơn.", List.of("list_orders"), List.of()));
        var response = post("/api/chat/messages", admin);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Có 2 đơn.");
        verify(client).generate(eq("Đơn hôm nay?"), anyList(), eq(admin));
        verifyNoInteractions(customerGeneration);
    }

    @Test void guestsAndCustomersNeverReachTheAdminTools() throws Exception {
        when(knowledge.search(anyString())).thenReturn(List.of());
        when(catalog.products(anyString())).thenReturn(List.of());
        when(customerGeneration.generate(anyString(), anyList(), anyList(), anyList()))
                .thenReturn(new ChatGenerationGateway.Reply("Chào bạn!", List.of(), List.of()));
        for (String authorization : new String[]{null, "Bearer " + token("USER"), "Bearer " + token("CUSTOMER"), "Bearer not-a-real-token"}) {
            var response = post("/api/chat/messages", authorization);
            assertThat(response.statusCode()).as(String.valueOf(authorization)).isEqualTo(200);
            assertThat(response.body()).contains("Chào bạn!");
        }
        verifyNoInteractions(client);
    }

    @Test void theSeparateAdminChatEndpointIsGone() throws Exception {
        assertThat(post("/api/admin/chat/messages", "Bearer " + token("ADMIN")).statusCode()).isIn(403, 404);
        verifyNoInteractions(client);
    }
}
