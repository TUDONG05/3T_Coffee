package threet.coffee.chatbot.rag;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GeminiEmbeddingClient implements RagEmbeddingGateway {
    private final String apiKey, model, base;
    private final int dimensions;
    private final RagHttp http = new RagHttp();

    public GeminiEmbeddingClient(@Value("${app.ai.api-key:}") String apiKey,
            @Value("${app.ai.embedding-model:gemini-embedding-001}") String model,
            @Value("${app.rag.dimensions:768}") int dimensions,
            @Value("${app.ai.base-url:https://generativelanguage.googleapis.com/v1beta}") String base) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.isBlank() ? "gemini-embedding-001" : model.replaceFirst("^models/", "");
        if (!this.model.equals("gemini-embedding-001"))
            throw new IllegalArgumentException("Supported embedding model: gemini-embedding-001");
        if (dimensions < 1 || dimensions > 3072) throw new IllegalArgumentException("Invalid embedding dimensions");
        this.dimensions = dimensions; this.base = RagHttp.base(base);
    }
    @Override public boolean configured() { return !apiKey.isBlank() && !base.isBlank(); }
    @Override public String model() { return model; }
    @Override public int dimensions() { return dimensions; }

    @Override public List<List<Double>> embedDocuments(List<String> texts, String title) {
        requireConfigured();
        if (texts.isEmpty() || texts.size() > 512) throw new IllegalStateException("Số đoạn tài liệu không hợp lệ.");
        List<List<Double>> result = new ArrayList<>();
        for (int offset = 0; offset < texts.size(); offset += 16) {
            var requests = texts.subList(offset, Math.min(offset + 16, texts.size())).stream()
                    .map(text -> request(text, "RETRIEVAL_DOCUMENT", title)).toList();
            JsonNode embeddings = http.call("Gemini", "POST", base + "/models/" + model + ":batchEmbedContents",
                    Map.of("x-goog-api-key", apiKey), Map.of("requests",requests)).body().path("embeddings");
            if (!embeddings.isArray() || embeddings.size() != requests.size())
                throw new IllegalStateException("Gemini trả số embedding không khớp tài liệu.");
            embeddings.forEach(item -> result.add(vector(item.path("values"))));
        }
        return result;
    }
    @Override public List<Double> embedQuery(String text) {
        requireConfigured();
        return vector(http.call("Gemini", "POST", base + "/models/" + model + ":embedContent",
                Map.of("x-goog-api-key",apiKey),request(text,"RETRIEVAL_QUERY",null)).body().path("embedding").path("values"));
    }
    private Map<String,Object> request(String text, String task, String title) {
        if (text == null || text.isBlank() || text.length() > 8000) throw new IllegalStateException("Nội dung embedding không hợp lệ.");
        Map<String,Object> request = new LinkedHashMap<>();
        request.put("model","models/" + model);
        request.put("content",Map.of("parts",List.of(Map.of("text",text))));
        request.put("taskType",task); request.put("outputDimensionality",dimensions);
        if (title != null && !title.isBlank()) request.put("title",title);
        return request;
    }
    private List<Double> vector(JsonNode node) {
        if (!node.isArray() || node.size() != dimensions) throw new IllegalStateException("Gemini trả embedding sai dimension.");
        List<Double> values = new ArrayList<>(); double norm = 0;
        for (JsonNode number : node) {
            if (!number.isNumber() || !Double.isFinite(number.doubleValue())) throw new IllegalStateException("Gemini trả embedding không hợp lệ.");
            double value = number.doubleValue(); values.add(value); norm += value * value;
        }
        if (!Double.isFinite(norm) || norm <= 0) throw new IllegalStateException("Gemini trả embedding rỗng.");
        double length = Math.sqrt(norm);
        return values.stream().map(value -> value / length).toList();
    }
    private void requireConfigured() {
        if (!configured()) throw new IllegalStateException("Chưa cấu hình GEMINI_API_KEY cho embedding.");
    }
}
