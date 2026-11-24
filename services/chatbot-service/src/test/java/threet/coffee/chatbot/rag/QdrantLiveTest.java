package threet.coffee.chatbot.rag;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.assertj.core.api.Assertions.*;

/** Opt-in real Qdrant contract test. Uses a dedicated random collection and no Gemini requests. */
@EnabledIfSystemProperty(named="qdrant.live",matches="true")
class QdrantLiveTest {
    @Test void actualQdrantSupportsCreateUpsertFilteredRetrievalAndDeletion() {
        var embedding = new GeminiEmbeddingClient("unused", "gemini-embedding-001", 3, "http://localhost");
        String prefix = "threet_contract_" + UUID.randomUUID().toString().replace("-", "");
        var q = new QdrantVectorClient("http://127.0.0.1:6333", "",prefix,embedding);
        try {
            q.replace(41,List.of(new RagVectorGateway.Chunk(41,"Cà phê","menu.txt",0,"Cà phê sữa",List.of(1.,0.,0.))));
            assertThat(q.search(List.of(1.,0.,0.),5,List.of(41L))).singleElement().satisfies(match -> {
                assertThat(match.documentId()).isEqualTo(41); assertThat(match.text()).isEqualTo("Cà phê sữa");
            });
            assertThat(q.search(List.of(1.,0.,0.),5,List.of(99L))).isEmpty();
            q.deleteFromIndex(41,q.indexIdentity());
            assertThat(q.search(List.of(1.,0.,0.),5,List.of(41L))).isEmpty();
        } finally {
            new RagHttp().call("Qdrant","DELETE","http://127.0.0.1:6333/collections/" + q.indexIdentity(),Map.of(),null);
        }
    }
}
