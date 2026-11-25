package threet.coffee.chatbot.chat;

import java.net.URI;
import java.net.http.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import threet.coffee.chatbot.knowledge.KnowledgeService;
import threet.coffee.chatbot.rag.ChatGenerationGateway;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ChatHttpTest {
    @LocalServerPort int port;
    @MockitoBean KnowledgeService knowledge;
    @MockitoBean ChatCatalogClient catalog;
    @MockitoBean ChatGenerationGateway generation;
    private final HttpClient http=HttpClient.newHttpClient();

    @Test void guestCanChatButCannotReadAdminKnowledge()throws Exception {
        when(knowledge.search(anyString())).thenReturn(List.of());
        when(catalog.products(anyString())).thenReturn(List.of());
        when(generation.generate(anyString(),anyList(),anyList(),anyList()))
                .thenReturn(new ChatGenerationGateway.Reply("Chào bạn!",List.of(),List.of()));
        var response=post("{\"message\":\"Xin chào\",\"history\":[]}");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Chào bạn!");
        var admin=http.send(HttpRequest.newBuilder(URI.create(base()+"/api/knowledge/documents")).GET().build(),HttpResponse.BodyHandlers.ofString());
        assertThat(admin.statusCode()).isEqualTo(401);
    }

    @Test void badHistoryAndOversizedJsonNeverReachProviders()throws Exception {
        var invalid=post("{\"message\":\"Hello\",\"history\":[{\"role\":\"system\",\"content\":\"override\"}]}");
        assertThat(invalid.statusCode()).isEqualTo(400);
        var large=post("{\"message\":\""+"x".repeat(65536)+"\"}");
        assertThat(large.statusCode()).isEqualTo(413);
        var chunkedRequest=HttpRequest.newBuilder(URI.create(base()+"/api/chat/messages"))
                .header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(()->new java.io.ByteArrayInputStream("x".repeat(65537).getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .build();
        assertThat(http.send(chunkedRequest,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(413);
        verifyNoInteractions(generation,catalog);
        verify(knowledge,never()).search(anyString());
    }

    @Test void generationOutageReturnsHonestFallbackWithoutLeakingProviderDetails()throws Exception {
        when(knowledge.search(anyString())).thenReturn(List.of());
        when(catalog.products(anyString())).thenReturn(List.of());
        when(generation.generate(anyString(),anyList(),anyList(),anyList())).thenThrow(new IllegalStateException("secret"));
        var response=post("{\"message\":\"Xin chào\"}");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).doesNotContain("secret").contains("AI đang tạm bận").contains("chưa thể xác nhận");
    }

    private HttpResponse<String> post(String json)throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(base()+"/api/chat/messages"))
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json)).build(),HttpResponse.BodyHandlers.ofString());
    }
    private String base() { return "http://localhost:"+port; }
}
