package threet.coffee.chatbot.knowledge;
import jakarta.persistence.*;
import java.time.LocalDateTime;
@Entity @Table(name="knowledge_documents") public class KnowledgeDocument {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    @Column(nullable=false,length=200) public String title;
    @Column(nullable=false,length=2000) public String description;
    @Column(nullable=false,length=255) public String filename;
    @Column(name="content_type",nullable=false,length=100) public String contentType;
    @Column(name="file_size",nullable=false) public long fileSize;
    @Column(nullable=false,length=20) public String status;
    @Column(name="error_message",length=500) public String errorMessage;
    @Column(name="deletion_requested",nullable=false) public boolean deletionRequested;
    @Column(name="embedding_model",length=100) public String embeddingModel;
    @Column(name="embedding_dimensions") public Integer embeddingDimensions;
    @Column(name="indexed_collection",length=200) public String indexedCollection;
    @Column(name="worker_owner",length=36) public String workerOwner;
    @Column(name="lease_until") public LocalDateTime leaseUntil;
    @Column(name="chunk_count",nullable=false) public int chunkCount;
    @Column(name="created_at",nullable=false) public LocalDateTime createdAt;
    @Column(name="updated_at",nullable=false) public LocalDateTime updatedAt;
}
