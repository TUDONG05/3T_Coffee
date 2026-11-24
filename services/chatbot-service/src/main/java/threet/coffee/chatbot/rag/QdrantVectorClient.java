package threet.coffee.chatbot.rag;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class QdrantVectorClient implements RagVectorGateway {
    private final String base, collection, prefix;
    private final int dimensions;
    private final Map<String,String> headers;
    private final RagHttp http = new RagHttp();

    public QdrantVectorClient(@Value("${app.rag.vector-store-url:http://localhost:6333}") String base,
            @Value("${app.rag.api-key:}") String apiKey,
            @Value("${app.rag.collection:coffee_knowledge}") String collection, RagEmbeddingGateway embedding) {
        this.base = RagHttp.base(base); this.dimensions = embedding.dimensions();
        if (collection == null || !collection.matches("[A-Za-z0-9_-]{1,80}")) throw new IllegalArgumentException("Invalid Qdrant collection");
        // Separate embedding spaces even when two models have equal dimensions.
        this.prefix = collection;
        this.collection = collectionName(embedding.model(), dimensions);
        headers = apiKey == null || apiKey.isBlank() ? Map.of() : Map.of("api-key",apiKey.trim());
    }
    @Override public boolean configured() { return !base.isBlank(); }
    @Override public String indexIdentity() { return collection; }
    @Override public void deleteFromIndex(long documentId, String indexIdentity) {
        if (indexIdentity == null || !indexIdentity.matches("[A-Za-z0-9_-]{1,192}"))
            throw new IllegalStateException("Không gian chỉ mục đã lưu không hợp lệ.");
        if (!configured()) throw new IllegalStateException("Chưa cấu hình QDRANT_URL.");
        deleteFrom(documentId, base + "/collections/" + indexIdentity);
    }
    private String path() {
        if (!configured()) throw new IllegalStateException("Chưa cấu hình QDRANT_URL.");
        return base + "/collections/" + collection;
    }
    private void ensureCollection() {
        var info = http.call("Qdrant","GET",path(),headers,null);
        if (info.status() == 404) {
            http.call("Qdrant","PUT",path(),headers,Map.of("vectors",Map.of("size",dimensions,"distance","Cosine")));
            info = http.call("Qdrant","GET",path(),headers,null);
        }
        JsonNode vectors = info.body().path("result").path("config").path("params").path("vectors");
        if (vectors.path("size").asInt(-1) != dimensions || !"Cosine".equalsIgnoreCase(vectors.path("distance").asText()))
            throw new IllegalStateException("Qdrant collection có dimension hoặc khoảng cách không tương thích.");
    }
    @Override public void replace(long documentId, List<Chunk> chunks) {
        if (documentId <= 0 || chunks.isEmpty() || chunks.size() > 512) throw new IllegalStateException("Các đoạn chỉ mục không hợp lệ.");
        chunks.forEach(chunk -> {
            if (chunk.documentId() != documentId || chunk.chunkIndex() < 0 || chunk.text() == null || chunk.text().isBlank())
                throw new IllegalStateException("Các đoạn chỉ mục không hợp lệ.");
            validateVector(chunk.vector());
        });
        ensureCollection();
        delete(documentId);
        for (int offset = 0; offset < chunks.size(); offset += 32) {
            var points = chunks.subList(offset, Math.min(offset + 32,chunks.size())).stream().map(chunk -> Map.of(
                    "id",UUID.nameUUIDFromBytes((documentId + ":" + chunk.chunkIndex()).getBytes(StandardCharsets.UTF_8)).toString(),
                    "vector",chunk.vector(),"payload",Map.of("document_id",documentId,"title",chunk.title(),
                            "filename",chunk.filename(),"chunk_index",chunk.chunkIndex(),"text",chunk.text()))).toList();
            var result = http.call("Qdrant","PUT",path() + "/points?wait=true",headers,Map.of("points",points));
            requireWrite(result);
        }
    }
    @Override public void delete(long documentId) {
        deleteFrom(documentId, path());
    }
    @Override public void delete(long documentId, String model, int indexedDimensions) {
        if (model == null || model.isBlank() || indexedDimensions <= 0) { delete(documentId); return; }
        if (!configured()) throw new IllegalStateException("Chưa cấu hình QDRANT_URL.");
        deleteFrom(documentId, base + "/collections/" + collectionName(model, indexedDimensions));
    }
    private String collectionName(String model, int size) {
        if (model == null || !model.matches("[A-Za-z0-9_-]{1,80}") || size < 1 || size > 3072)
            throw new IllegalStateException("Cấu hình chỉ mục tài liệu không hợp lệ.");
        return prefix + "_" + model + "_" + size;
    }
    private void deleteFrom(long documentId, String collectionPath) {
        if (documentId <= 0) throw new IllegalStateException("Mã tài liệu không hợp lệ.");
        var result = http.call("Qdrant","POST",collectionPath + "/points/delete?wait=true",headers,
                Map.of("filter",Map.of("must",List.of(Map.of("key","document_id","match",Map.of("value",documentId))))));
        if (result.status() != 404) requireWrite(result);
    }
    private void requireWrite(RagHttp.Result result) {
        if (result.status() == 404 || !"ok".equals(result.body().path("status").asText())
                || !"completed".equals(result.body().path("result").path("status").asText()))
            throw new IllegalStateException("Qdrant chưa xác nhận hoàn tất cập nhật chỉ mục.");
    }
    @Override public List<Match> search(List<Double> vector, int limit) {
        return search(vector, limit, null);
    }
    @Override public List<Match> search(List<Double> vector, int limit, List<Long> documentIds) {
        validateVector(vector);
        if (documentIds != null && documentIds.isEmpty()) return List.of();
        Map<String,Object> requestPayload = new LinkedHashMap<>();
        requestPayload.put("query",vector); requestPayload.put("limit",Math.max(1,Math.min(limit,50))); requestPayload.put("with_payload",true);
        if (documentIds != null) requestPayload.put("filter",Map.of("must",List.of(Map.of("key","document_id","match",Map.of("any",documentIds)))));
        var response = http.call("Qdrant","POST",path() + "/points/query",headers,
                requestPayload);
        if (response.status() == 404) return List.of();
        JsonNode points = response.body().path("result").path("points");
        if (!points.isArray()) throw new IllegalStateException("Qdrant trả kết quả tìm kiếm không hợp lệ.");
        List<Match> result = new ArrayList<>();
        for (var point : points) {
            var payload = point.path("payload");
            long id = payload.path("document_id").asLong(0);
            int index = payload.path("chunk_index").asInt(-1);
            double score = point.path("score").asDouble(Double.NaN);
            String text = payload.path("text").asText();
            if (id <= 0 || index < 0 || !Double.isFinite(score) || text.isBlank() || text.length() > 8000)
                throw new IllegalStateException("Qdrant trả nguồn tài liệu không hợp lệ.");
            result.add(new Match(id,payload.path("title").asText(),payload.path("filename").asText(),index,text,score));
        }
        return result;
    }
    private void validateVector(List<Double> vector) {
        if (vector == null || vector.size() != dimensions || vector.stream().anyMatch(v -> v == null || !Double.isFinite(v)))
            throw new IllegalStateException("Vector không khớp dimension của chỉ mục.");
    }
}
