package threet.coffee.chatbot.rag;

import java.util.List;

public interface ChatGenerationGateway {
    record Turn(String role, String content) {}
    record Source(long documentId, String title, String filename, int chunkIndex, String text) {}
    record Product(long id, String name, long price, String imageUrl, String description) {}
    record Reply(String answer, List<Integer> sourceIds, List<Long> productIds) {}

    Reply generate(String message, List<Turn> history, List<Source> sources, List<Product> products);
}
