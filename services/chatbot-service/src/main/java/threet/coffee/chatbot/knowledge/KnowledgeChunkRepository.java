package threet.coffee.chatbot.knowledge;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk,Long> {
    void deleteByDocumentId(Long documentId);
    List<KnowledgeChunk> findByDocumentIdOrderByChunkIndexAsc(Long documentId);
}
