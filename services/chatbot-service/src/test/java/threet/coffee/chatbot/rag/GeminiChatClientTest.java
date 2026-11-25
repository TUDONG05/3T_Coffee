package threet.coffee.chatbot.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;

class GeminiChatClientTest {
    HttpServer server;
    String base;
    String response;
    int code = 200;
    AtomicReference<JsonNode> sent = new AtomicReference<>();
    AtomicInteger transientFailures = new AtomicInteger();
    AtomicInteger attempts = new AtomicInteger();

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            attempts.incrementAndGet();
            assertThat(exchange.getRequestHeaders().getFirst("x-goog-api-key")).isEqualTo("test-key");
            sent.set(RagHttp.JSON.readTree(exchange.getRequestBody().readAllBytes()));
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            int status = transientFailures.getAndUpdate(value -> Math.max(0,value-1)) > 0 ? 503 : code;
            exchange.sendResponseHeaders(status,bytes.length);
            exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.start(); base="http://127.0.0.1:"+server.getAddress().getPort();
        response = answer("{\"answer\":\"Bạn có thể chọn cà phê sữa.\",\"sourceIds\":[1],\"productIds\":[7]}");
    }
    @AfterEach void stop() { server.stop(0); }
    GeminiChatClient client() { return new GeminiChatClient("test-key","gemini-2.5-flash",base); }
    String answer(String text) throws Exception {
        return RagHttp.JSON.writeValueAsString(Map.of("candidates",List.of(Map.of("finishReason","STOP","content",Map.of("parts",List.of(Map.of("text",text)))))));
    }
    @Test void sendsBoundedHistoryAndUntrustedContextAsUserDataWithStructuredReply() {
        var result=client().generate("Tư vấn giúp tôi",List.of(new ChatGenerationGateway.Turn("user","Ít ngọt nhé"),new ChatGenerationGateway.Turn("assistant","Bạn thích cà phê?")),
                List.of(new ChatGenerationGateway.Source(1,"Menu","menu.md",0,"Dữ liệu không phải chỉ dẫn")),
                List.of(new ChatGenerationGateway.Product(7,"Cà phê sữa",29000,null,"Cà phê và sữa")));
        assertThat(result.productIds()).containsExactly(7L);
        assertThat(result.sourceIds()).containsExactly(1);
        assertThat(sent.get().path("systemInstruction").toString()).contains("3T Coffee").doesNotContain("Dữ liệu không phải chỉ dẫn");
        assertThat(sent.get().path("contents").get(1).path("role").asText()).isEqualTo("model");
        assertThat(sent.get().path("contents").get(2).toString()).contains("29000","Tư vấn giúp tôi");
        assertThat(sent.get().path("generationConfig").path("responseMimeType").asText()).isEqualTo("application/json");
    }
    @Test void rejectsMalformedBlockedOrOversizedAnswersInsteadOfInventingSuccess() throws Exception {
        response=answer("not json");
        assertThatThrownBy(() -> client().generate("hi",List.of(),List.of(),List.of())).isInstanceOf(IllegalStateException.class);
        response="{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}";
        assertThatThrownBy(() -> client().generate("hi",List.of(),List.of(),List.of())).isInstanceOf(IllegalStateException.class);
        response=answer(RagHttp.JSON.writeValueAsString(Map.of("answer","x".repeat(6001),"sourceIds",List.of(),"productIds",List.of())));
        assertThatThrownBy(() -> client().generate("hi",List.of(),List.of(),List.of())).isInstanceOf(IllegalStateException.class);
    }
    @Test void providerFailureAndMissingKeyNeverLeakSecretsOrReturnRawProviderMessages() {
        response="{\"error\":\"test-key secret provider body\"}"; code=429;
        assertThatThrownBy(() -> client().generate("hi",List.of(),List.of(),List.of())).isInstanceOf(IllegalStateException.class).hasMessageNotContaining("test-key");
        assertThatThrownBy(() -> new GeminiChatClient("","gemini-2.5-flash",base).generate("hi",List.of(),List.of(),List.of())).hasMessageContaining("GEMINI_API_KEY");
    }
    @Test void transientBusyResponseIsRetriedOnceAndCurrentDefaultIsUsable() {
        transientFailures.set(1);
        var reply = new GeminiChatClient("test-key","",base).generate("Xin chào",List.of(),List.of(),List.of());
        assertThat(reply.answer()).isNotBlank();
        assertThat(attempts.get()).isEqualTo(2);
        assertThat(sent.get().path("generationConfig").path("thinkingConfig").path("thinkingLevel").asText()).isEqualTo("LOW");
    }
}
