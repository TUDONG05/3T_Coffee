package threet.coffee.chatbot.knowledge;
import jakarta.persistence.*;
@Entity @Table(name="knowledge_chunks") public class KnowledgeChunk {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    @Column(name="document_id",nullable=false) public Long documentId;
    @Column(name="chunk_index",nullable=false) public int chunkIndex;
    @Column(name="chunk_text",nullable=false,columnDefinition="TEXT") public String text;
}
