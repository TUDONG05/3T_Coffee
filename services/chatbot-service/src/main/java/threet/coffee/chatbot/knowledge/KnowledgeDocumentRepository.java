package threet.coffee.chatbot.knowledge;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument,Long> {
    @Query("select d from KnowledgeDocument d where lower(d.title) like :pattern escape '!' or lower(d.filename) like :pattern escape '!'")  Page<KnowledgeDocument> search(@Param("pattern") String pattern, Pageable pageable);
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)  Optional<KnowledgeDocument> findFirstByStatusOrderByIdAsc(String status);
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE) @Query("select d from KnowledgeDocument d where d.id = :id")  Optional<KnowledgeDocument> lockById(@Param("id") Long id);
    @Query("select d.id from KnowledgeDocument d where d.status = 'READY' and d.embeddingModel = :model and d.embeddingDimensions = :dimensions and d.indexedCollection = :index")
    List<Long> readyIds(@Param("model") String model, @Param("dimensions") int dimensions, @Param("index") String index);
    @Query("select d.id from KnowledgeDocument d where d.status in ('PROCESSING','DELETING') and (d.leaseUntil is null or d.leaseUntil <= :cutoff)")
    List<Long> expiredWorkIds(@Param("cutoff") java.time.LocalDateTime cutoff);
}
