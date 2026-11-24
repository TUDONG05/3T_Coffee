package threet.coffee.chatbot.knowledge;
import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.*;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.chatbot.rag.*;
@Service @EnableScheduling public class KnowledgeService {
    private final KnowledgeDocumentRepository documents;
    private final KnowledgeContentRepository contents;
    private final KnowledgeChunkRepository chunks;
    private final DocumentParser parser;
    private final RagEmbeddingGateway embeddings;
    private final RagVectorGateway vectors;
    private final TransactionTemplate tx;
    private final boolean workerEnabled;
    private final AtomicBoolean working=new AtomicBoolean();
    private final ScheduledExecutorService heartbeats = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "knowledge-lease-heartbeat");
        thread.setDaemon(true);
        return thread;
    });
    @PreDestroy
    public void close() { heartbeats.shutdownNow(); }
    public KnowledgeService(KnowledgeDocumentRepository documents,KnowledgeContentRepository contents,KnowledgeChunkRepository chunks,  DocumentParser parser,RagEmbeddingGateway embeddings,RagVectorGateway vectors,TransactionTemplate tx,  @Value("${app.knowledge.worker-enabled:true}") boolean workerEnabled) {
        this.documents=documents;
        this.contents=contents;
        this.chunks=chunks;
        this.parser=parser;
        this.embeddings=embeddings;
        this.vectors=vectors;
        this.tx=tx;
        this.workerEnabled=workerEnabled;
    }
    public Page<KnowledgeDtos.Document> list(String query,int page,int size) {
        if(page<0 || size<1 || size>50 || query.length()>200) throw bad("Tham số phân trang hoặc tìm kiếm không hợp lệ.");
        String escaped=query.strip().toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_");
        return documents.search("%"+escaped+"%",PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"id"))).map(KnowledgeDtos.Document::from);
    }
    public KnowledgeDtos.Detail upload(MultipartFile file,String title,String description) {
        validateMetadata(title,description);
        if(file.getSize()>DocumentParser.MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Tệp vượt quá giới hạn 10 MB.");
        String filename=filename(file.getOriginalFilename());
        byte[] bytes;
        try {
            bytes=file.getBytes();
        }
        catch(IOException ex) {
            throw bad("Không đọc được tệp tải lên.");
        }
        DocumentParser.Parsed parsed;
        try {
            parsed=parser.parse(filename,bytes);
        }
        catch(IllegalArgumentException ex) {
            throw bad(ex.getMessage());
        }
        return tx.execute(status -> {
            var d=new KnowledgeDocument();
            d.title=title.strip();
            d.description=description==null?"":description.strip();
            d.filename=filename;
            d.contentType=parsed.contentType();
            d.fileSize=bytes.length;
            d.status="QUEUED";
            d.createdAt=now();
            d.updatedAt=d.createdAt;
            d.chunkCount=parsed.chunks().size();
            documents.saveAndFlush(d);
            var content=new KnowledgeContent();
            content.documentId=d.id;
            content.fileBytes=bytes;
            content.extractedText=parsed.text();
            contents.save(content);
            for(int i=0;
            i<parsed.chunks().size();
            i++) {
                var chunk=new KnowledgeChunk();
                chunk.documentId=d.id;
                chunk.chunkIndex=i;
                chunk.text=parsed.chunks().get(i);
                chunks.save(chunk);
            }
            return KnowledgeDtos.Detail.from(d,parsed.text());
        }
        );
    }
    public KnowledgeDtos.Detail detail(long id) {
        return tx.execute(status -> KnowledgeDtos.Detail.from(get(id),content(id).extractedText));
    }
    public KnowledgeDtos.Download download(long id) {
        return tx.execute(status -> {
            var d=get(id);
            return new KnowledgeDtos.Download(d.filename,d.contentType,content(id).fileBytes);
        }
        );
    }
    public KnowledgeDtos.Detail update(long id,KnowledgeDtos.Metadata metadata) {
        validateMetadata(metadata.title(),metadata.description());
        return tx.execute(status -> {
            var d=lock(id);
            requireIdle(d);
            d.title=metadata.title().strip();
            d.description=metadata.description()==null?"":metadata.description().strip();
            queue(d);
            return KnowledgeDtos.Detail.from(d,content(id).extractedText);
        }
        );
    }
    public KnowledgeDtos.Detail reindex(long id) {
        return tx.execute(status -> {
            var d=lock(id);
            requireIdle(d);
            if(d.status.equals("QUEUED"))throw conflict("Tài liệu đã được xếp hàng xử lý.");
            queue(d);
            return KnowledgeDtos.Detail.from(d,content(id).extractedText);
        }
        );
    }
    public void delete(long id) {
        String owner = UUID.randomUUID().toString();
        tx.executeWithoutResult(status -> {
            var d = lock(id);
            if (List.of("PROCESSING", "DELETING").contains(d.status))
                throw conflict("Tài liệu đang xử lý. Vui lòng chờ.");
            d.deletionRequested = true;
            d.status = "DELETING";
            claim(d, owner);
        });
        var heartbeat = heartbeat(id, owner);
        try {
            // Hold the row lock during the bounded Qdrant operation: a stale worker
            // cannot write vectors after another owner has claimed this document.
            tx.executeWithoutResult(status -> {
                var d = owned(id, owner);
                deleteVectors(d);
                chunks.deleteByDocumentId(id);
                contents.deleteById(id);
                documents.delete(d);
            });
        } catch (RuntimeException ex) {
            fail(id, owner, "Không xóa được chỉ mục Qdrant. Kiểm tra kết nối rồi thử xóa lại.");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Không xóa được chỉ mục Qdrant. Tài liệu được giữ lại để thử lại.");
        } finally {
            heartbeat.cancel(false);
        }
    }
    public List<KnowledgeDtos.SearchResult> search(String query) {
        if(query==null || query.isBlank() || query.length()>2000)throw bad("Nhập nội dung tra cứu tối đa 2.000 ký tự.");
        try {
            var readyIds = documents.readyIds(embeddings.model(), embeddings.dimensions(), vectors.indexIdentity());
            if (readyIds.isEmpty()) return List.of();
            var matches=vectors.search(embeddings.embedQuery(query.strip()),20,readyIds);
            List<KnowledgeDtos.SearchResult> result=new ArrayList<>();
            for(var match:matches) {
                var d=documents.findById(match.documentId());
                if(d.isPresent() && "READY".equals(d.get().status) && embeddings.model().equals(d.get().embeddingModel) && Integer.valueOf(embeddings.dimensions()).equals(d.get().embeddingDimensions) && vectors.indexIdentity().equals(d.get().indexedCollection)) {
                    result.add(new KnowledgeDtos.SearchResult(d.get().id,d.get().title,d.get().filename,match.chunkIndex(),match.text(),match.score()));
                    if(result.size()==5)break;
                }
            }
            return result;
        }
        catch(RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Chưa thể truy xuất tri thức. Kiểm tra cấu hình Gemini và Qdrant rồi thử lại.");
        }
    }
    public KnowledgeDtos.Config config() {
        return new KnowledgeDtos.Config(embeddings.configured(),embeddings.model(),embeddings.dimensions(),vectors.configured());
    }
    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        // A second JVM must not reset another worker's live job.
        tx.executeWithoutResult(status -> {
            for (var id : documents.expiredWorkIds(now())) {
                var current = documents.lockById(id);
                if (current.isEmpty()) continue;
                var d = current.get();
                if (!List.of("PROCESSING", "DELETING").contains(d.status)) continue;
                if (d.leaseUntil != null && d.leaseUntil.isAfter(now())) continue;
                if (d.status.equals("PROCESSING")) queue(d);
                else {
                    d.status = "FAILED";
                    d.errorMessage = "Lần xóa trước bị gián đoạn. Vui lòng thử xóa lại.";
                    release(d);
                    documents.save(d);
                }
            }
        });
    }
    @Scheduled(fixedDelayString="${app.knowledge.worker-delay-ms:1500}")  public void scheduledProcess() {
        if(workerEnabled)processNext();
    }
    public void processNext() {
        if(!working.compareAndSet(false,true))return;
        Long id=null;
        String owner = UUID.randomUUID().toString();
        ScheduledFuture<?> heartbeat = null;
        try {
            recover();
            var work=tx.execute(status -> {
                var next=documents.findFirstByStatusOrderByIdAsc("QUEUED");
                if(next.isEmpty())return null;
                var d=next.get();
                if (!"QUEUED".equals(d.status)) return null;
                d.status="PROCESSING";
                d.errorMessage=null;
                claim(d, owner);
                return new Work(d.id,d.title,d.filename,chunks.findByDocumentIdOrderByChunkIndexAsc(d.id).stream().map(c->c.text).toList());
            }
            );
            if(work==null)return;
            id=work.id();
            heartbeat = heartbeat(id, owner);
            var values=embeddings.embedDocuments(work.texts(),work.title());
            if(values.size()!=work.texts().size())throw new IllegalStateException("Embedding count mismatch");
            List<RagVectorGateway.Chunk> points=new ArrayList<>();
            for(int i=0;
            i<values.size();
            i++)points.add(new RagVectorGateway.Chunk(work.id(),work.title(),work.filename(),i,work.texts().get(i),values.get(i)));
            String targetIndex = vectors.indexIdentity();
            tx.executeWithoutResult(status -> {
                var d = owned(work.id(), owner);
                if (d.indexedCollection != null && !d.indexedCollection.equals(targetIndex))
                    vectors.deleteFromIndex(d.id, d.indexedCollection);
                // Commit the cleanup identity before a possibly partial remote write.
                d.indexedCollection = targetIndex;
                d.embeddingModel = embeddings.model();
                d.embeddingDimensions = embeddings.dimensions();
                documents.save(d);
            });
            tx.executeWithoutResult(status -> {
                var d = owned(work.id(), owner);
                vectors.replace(work.id(), points);
                d.status="READY";
                d.embeddingModel=embeddings.model();
                d.embeddingDimensions=embeddings.dimensions();
                d.errorMessage=null;
                release(d);
                documents.save(d);
            }
            );
        }
        catch(RuntimeException ex) {
            if(id!=null)fail(id,owner,"Không lập được chỉ mục. Kiểm tra API key/model Gemini, cấu hình và kết nối Qdrant rồi thử lại.");
        }
        finally {
            if (heartbeat != null) heartbeat.cancel(false);
            working.set(false);
        }
    }
    private record Work(long id,String title,String filename,List<String> texts) {
    }
    private void fail(long id, String owner, String message) {
        tx.executeWithoutResult(status -> {
            var existing = documents.lockById(id);
            if (existing.isEmpty() || !owner.equals(existing.get().workerOwner)) return;
            var d = existing.get();
            d.status = "FAILED";
            d.errorMessage = message;
            release(d);
            documents.save(d);
        });
    }
    private void queue(KnowledgeDocument d) {
        d.status = "QUEUED";
        d.errorMessage = null;
        release(d);
        documents.save(d);
    }
    private void claim(KnowledgeDocument d, String owner) {
        d.workerOwner = owner;
        d.leaseUntil = now().plusMinutes(5);
        d.updatedAt = now();
        documents.save(d);
    }
    private void release(KnowledgeDocument d) {
        d.workerOwner = null;
        d.leaseUntil = null;
        d.updatedAt = now();
    }
    private KnowledgeDocument owned(long id, String owner) {
        var d = lock(id);
        if (!owner.equals(d.workerOwner) || d.leaseUntil == null || !d.leaseUntil.isAfter(now()))
            throw new IllegalStateException("Document worker ownership expired");
        return d;
    }
    private ScheduledFuture<?> heartbeat(long id, String owner) {
        return heartbeats.scheduleAtFixedRate(() -> {
            try {
                tx.executeWithoutResult(status -> {
                    var current = documents.lockById(id);
                    if (current.isPresent() && owner.equals(current.get().workerOwner))
                        claim(current.get(), owner);
                });
            } catch (RuntimeException ignored) {
                // Processing checks the persisted lease before any vector mutation.
            }
        }, 30, 30, TimeUnit.SECONDS);
    }
    private void deleteVectors(KnowledgeDocument d) {
        if (d.indexedCollection != null) vectors.deleteFromIndex(d.id, d.indexedCollection);
        // Unindexed uploads have no vectors and can be removed without provider setup.
    }
    private void requireIdle(KnowledgeDocument d) {
        if(d.deletionRequested)throw conflict("Tài liệu đang chờ xóa. Vui lòng thử xóa lại.");
        if(List.of("PROCESSING","DELETING").contains(d.status))throw conflict("Tài liệu đang xử lý. Vui lòng chờ.");
    }
    private KnowledgeDocument get(long id) {
        return documents.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy tài liệu."));
    }
    private KnowledgeDocument lock(long id) {
        return documents.lockById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy tài liệu."));
    }
    private KnowledgeContent content(long id) {
        return contents.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy nội dung tài liệu."));
    }
    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }
    private static void validateMetadata(String title,String description) {
        if(title==null || title.isBlank() || title.length()>200 || description!=null && description.length()>2000)throw bad("Tiêu đề cần 1–200 ký tự, mô tả tối đa 2.000 ký tự.");
    }
    private static String filename(String raw) {
        String name=raw==null?"":raw.replace('\\','/');
        name=name.substring(name.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}]","").strip();
        if(name.isEmpty() || name.length()>255)throw bad("Tên tệp không hợp lệ.");
        return name;
    }
    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);
    }
    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT,message);
    }
}
