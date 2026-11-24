package threet.coffee.chatbot.knowledge;
import java.time.LocalDateTime;
import jakarta.validation.constraints.*;
public final class KnowledgeDtos {
    private KnowledgeDtos() {
    }
    public record Document(long id,String title,String description,String filename,String contentType,long fileSize,String status,String errorMessage,int chunkCount,LocalDateTime createdAt,LocalDateTime updatedAt,boolean deletionRequested,String embeddingModel,Integer embeddingDimensions) {
        public static Document from(KnowledgeDocument d) {
            return new Document(d.id,d.title,d.description,d.filename,d.contentType,d.fileSize,d.status,d.errorMessage,d.chunkCount,d.createdAt,d.updatedAt,d.deletionRequested,d.embeddingModel,d.embeddingDimensions);
        }
    }
    public record Detail(long id,String title,String description,String filename,String contentType,long fileSize,String status,String errorMessage,int chunkCount,LocalDateTime createdAt,LocalDateTime updatedAt,String textPreview,boolean deletionRequested,String embeddingModel,Integer embeddingDimensions) {
        public static Detail from(KnowledgeDocument d,String text) {
            return new Detail(d.id,d.title,d.description,d.filename,d.contentType,d.fileSize,d.status,d.errorMessage,d.chunkCount,d.createdAt,d.updatedAt,text.substring(0,Math.min(text.length(),12000)),d.deletionRequested,d.embeddingModel,d.embeddingDimensions);
        }
    }
    public record Metadata(@NotBlank @Size(max=200) String title,@Size(max=2000) String description) {
    }
    public record SearchRequest(@NotBlank @Size(max=2000) String query) {
    }
    public record Config(boolean embeddingConfigured,String embeddingModel,int dimensions,boolean vectorStoreConfigured) {
    }
    public record Download(String filename,String contentType,byte[] bytes) {
    }
    public record SearchResult(long documentId,String title,String filename,int chunkIndex,String text,double score) {
    }
}
