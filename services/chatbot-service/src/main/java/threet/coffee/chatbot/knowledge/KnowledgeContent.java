package threet.coffee.chatbot.knowledge;
import jakarta.persistence.*;
@Entity @Table(name="knowledge_content") public class KnowledgeContent {
    @Id @Column(name="document_id") public Long documentId;
    @Lob @Column(name="file_bytes",nullable=false,columnDefinition="LONGBLOB") public byte[] fileBytes;
    @Column(name="extracted_text",nullable=false,columnDefinition="LONGTEXT") public String extractedText;
}
