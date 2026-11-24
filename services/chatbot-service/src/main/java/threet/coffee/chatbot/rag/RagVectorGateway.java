package threet.coffee.chatbot.rag;

import java.util.List;

public interface RagVectorGateway {
    record Chunk(long documentId, String title, String filename, int chunkIndex, String text, List<Double> vector) {}
    record Match(long documentId, String title, String filename, int chunkIndex, String text, double score) {}
    void replace(long documentId, List<Chunk> chunks);
    void delete(long documentId);
    default void delete(long documentId, String model, int dimensions) { delete(documentId); }
    default String indexIdentity() { return "default"; }
    default void deleteFromIndex(long documentId, String indexIdentity) { delete(documentId); }
    List<Match> search(List<Double> vector, int limit);
    default List<Match> search(List<Double> vector, int limit, List<Long> documentIds) { return search(vector, limit); }
    boolean configured();
}
