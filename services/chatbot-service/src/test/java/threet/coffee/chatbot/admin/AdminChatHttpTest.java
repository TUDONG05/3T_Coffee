package threet.coffee.chatbot.admin;

import java.net.URI;
import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AdminChatHttpTest {
    @LocalServerPort int port;
    @MockitoBean GeminiAdminChatClient client;

    @Test void anonymousAndMalformedTokensNeverReachTheModel() throws Exception {
        var http = HttpClient.newHttpClient();
        for (String header : new String[] {null, "Bearer not-a-real-token"}) {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/admin/chat/messages"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"Đơn hôm nay?\",\"history\":[]}"));
            if (header != null) request.header("Authorization", header);
            assertThat(http.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
        }
        verifyNoInteractions(client);
    }
}
