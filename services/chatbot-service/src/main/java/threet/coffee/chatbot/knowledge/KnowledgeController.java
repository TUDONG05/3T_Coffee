package threet.coffee.chatbot.knowledge;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.nio.charset.StandardCharsets;
import java.util.List;
@RestController @RequestMapping("/api/knowledge") public class KnowledgeController {
    private final KnowledgeService service;
    public KnowledgeController(KnowledgeService service) {
        this.service=service;
    }
    @GetMapping("/config") public KnowledgeDtos.Config config() {
        return service.config();
    }
    @GetMapping("/documents") public Page<KnowledgeDtos.Document> list(@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size) {
        return service.list(q,page,size);
    }
    @PostMapping(value="/documents",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.ACCEPTED)  public KnowledgeDtos.Detail upload(@RequestParam MultipartFile file,@RequestParam String title,@RequestParam(defaultValue="") String description) {
        return service.upload(file,title,description);
    }
    @GetMapping("/documents/{id}") public KnowledgeDtos.Detail detail(@PathVariable long id) {
        return service.detail(id);
    }
    @PatchMapping("/documents/{id}") public KnowledgeDtos.Detail update(@PathVariable long id,@Valid @RequestBody KnowledgeDtos.Metadata metadata) {
        return service.update(id,metadata);
    }
    @PostMapping("/documents/{id}/reindex") @ResponseStatus(HttpStatus.ACCEPTED) public KnowledgeDtos.Detail reindex(@PathVariable long id) {
        return service.reindex(id);
    }
    @DeleteMapping("/documents/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable long id) {
        service.delete(id);
    }
    @GetMapping("/documents/{id}/download") public ResponseEntity<byte[]> download(@PathVariable long id) {
        var d=service.download(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(d.contentType()))   .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(d.filename(),StandardCharsets.UTF_8).build().toString())   .header("X-Content-Type-Options","nosniff").body(d.bytes());
    }
    @PostMapping("/search") public List<KnowledgeDtos.SearchResult> search(@Valid @RequestBody KnowledgeDtos.SearchRequest request) {
        return service.search(request.query());
    }
}
