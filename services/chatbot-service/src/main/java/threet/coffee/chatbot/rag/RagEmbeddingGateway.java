package threet.coffee.chatbot.rag;

import java.util.List;

public interface RagEmbeddingGateway {
    List<List<Double>> embedDocuments(List<String> texts, String title);
    List<Double> embedQuery(String text);
    String model();
    int dimensions();
    boolean configured();
}
