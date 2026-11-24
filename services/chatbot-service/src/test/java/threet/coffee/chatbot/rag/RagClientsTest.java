package threet.coffee.chatbot.rag;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class RagClientsTest {
    HttpServer server;
    String base;
    List<String> calls = new ArrayList<>();
    AtomicReference<String> body = new AtomicReference<>();
    AtomicReference<String> response = new AtomicReference<>("{}");
    int code = 200;
    long bodyDelay;

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, bytes.length);
            if (bodyDelay > 0) try { Thread.sleep(bodyDelay); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start(); base = "http://127.0.0.1:" + server.getAddress().getPort();
    }
    @AfterEach void stop() { server.stop(0); }
    GeminiEmbeddingClient gemini() { return new GeminiEmbeddingClient("test-key", "gemini-embedding-001", 3, base); }

    @Test void documentBatchIsTypedAndNormalized() {
        response.set("{\"embeddings\":[{\"values\":[3,4,0]},{\"values\":[0,0,2]}]}");
        var vectors = gemini().embedDocuments(List.of("coffee", "tea"), "Menu");
        assertThat(vectors).hasSize(2);
        assertThat(vectors.getFirst()).containsExactly(.6, .8, 0.);
        assertThat(body.get()).contains("RETRIEVAL_DOCUMENT", "outputDimensionality", "Menu");
        assertThat(calls).containsExactly("POST /models/gemini-embedding-001:batchEmbedContents");
    }
    @Test void queryUsesRetrievalQueryAndRejectsBadDimensions() {
        response.set("{\"embedding\":{\"values\":[1,0,0]}}");
        assertThat(gemini().embedQuery("coffee")).containsExactly(1., 0., 0.);
        assertThat(body.get()).contains("RETRIEVAL_QUERY").doesNotContain("RETRIEVAL_DOCUMENT");
        response.set("{\"embedding\":{\"values\":[1,0]}}");
        assertThatThrownBy(() -> gemini().embedQuery("coffee")).isInstanceOf(IllegalStateException.class);
    }
    @Test void providerSecretsNeverLeakAndMissingKeyDoesNotCallProvider() {
        code = 429; response.set("{\"error\":\"test-key provider secret\"}");
        assertThatThrownBy(() -> gemini().embedQuery("coffee")).hasMessageContaining("429").hasMessageNotContaining("test-key");
        calls.clear();
        var missing = new GeminiEmbeddingClient("", "gemini-embedding-001", 3, base);
        assertThat(missing.configured()).isFalse();
        assertThatThrownBy(() -> missing.embedQuery("coffee")).hasMessageContaining("GEMINI_API_KEY");
        assertThat(calls).isEmpty();
    }
    @Test void qdrantValidatesCollectionBeforeReplaceAndUsesWait() {
        response.set("{\"result\":{\"status\":\"completed\",\"config\":{\"params\":{\"vectors\":{\"size\":3,\"distance\":\"Cosine\"}}}},\"status\":\"ok\"}");
        var q = new QdrantVectorClient(base, "", "knowledge", gemini());
        q.replace(7, List.of(new RagVectorGateway.Chunk(7,"Menu","menu.txt",0,"Coffee",List.of(1.,0.,0.))));
        assertThat(calls).anyMatch(c -> c.contains("points/delete?wait=true"));
        assertThat(calls).anyMatch(c -> c.startsWith("PUT ") && c.endsWith("/points?wait=true"));
        assertThat(body.get()).contains("document_id", "chunk_index", "Coffee");
    }
    @Test void incompatibleCollectionIsNotDeletedOrOverwritten() {
        response.set("{\"result\":{\"status\":\"completed\",\"config\":{\"params\":{\"vectors\":{\"size\":8,\"distance\":\"Cosine\"}}}}}");
        var q = new QdrantVectorClient(base,"","knowledge",gemini());
        assertThatThrownBy(() -> q.replace(7,List.of(new RagVectorGateway.Chunk(7,"Menu","m.txt",0,"text",List.of(1.,0.,0.))))).hasMessageContaining("dimension");
        assertThat(calls).hasSize(1);
    }
    @Test void searchReturnsSourcesAndMissingCollectionIsEmpty() {
        response.set("{\"result\":{\"points\":[{\"score\":0.9,\"payload\":{\"document_id\":7,\"title\":\"Menu\",\"filename\":\"m.txt\",\"chunk_index\":0,\"text\":\"Coffee\"}}]}}");
        var q = new QdrantVectorClient(base,"","knowledge",gemini());
        assertThat(q.search(List.of(1.,0.,0.),5).getFirst().documentId()).isEqualTo(7);
        code=404;
        assertThat(q.search(List.of(1.,0.,0.),5)).isEmpty();
    }
    @Test void stalledResponseBodyIsBoundedByWholeRequestDeadline() {
        bodyDelay = 1500;
        var http = new RagHttp(Duration.ofMillis(150));
        long before = System.nanoTime();
        assertThatThrownBy(() -> http.call("Test","GET",base,Map.of(),null)).isInstanceOf(IllegalStateException.class);
        assertThat(Duration.ofNanos(System.nanoTime()-before)).isLessThan(Duration.ofSeconds(1));
    }
    @Test void oversizedProviderResponseIsRejectedWithoutUnboundedBuffering() {
        response.set("x".repeat(4*1024*1024+1));
        assertThatThrownBy(() -> new RagHttp().call("Test","GET",base,Map.of(),null)).isInstanceOf(IllegalStateException.class);
    }
    @Test void deletionUsesPersistedEmbeddingSpaceAndRequiresAcknowledgement() {
        var q = new QdrantVectorClient(base,"","knowledge",gemini());
        response.set("{\"status\":\"ok\",\"result\":{\"status\":\"completed\"}}");
        q.delete(7,"gemini-embedding-001",768);
        assertThat(calls.getLast()).contains("knowledge_gemini-embedding-001_768/points/delete?wait=true");
        response.set("{\"status\":\"ok\",\"result\":{\"status\":\"acknowledged\"}}");
        assertThatThrownBy(() -> q.delete(7)).hasMessageContaining("Qdrant");
    }
    @Test void retrievalFiltersReadyDocumentIdsAtVectorStoreBeforeTopK() {
        response.set("{\"result\":{\"points\":[]}}");
        var q = new QdrantVectorClient(base,"","knowledge",gemini());
        q.search(List.of(1.,0.,0.),5,List.of(7L,9L));
        assertThat(body.get()).contains("\"filter\"", "\"document_id\"", "\"any\":[7,9]");
        calls.clear();
        assertThat(q.search(List.of(1.,0.,0.),5,List.of())).isEmpty();
        assertThat(calls).isEmpty();
    }
}
