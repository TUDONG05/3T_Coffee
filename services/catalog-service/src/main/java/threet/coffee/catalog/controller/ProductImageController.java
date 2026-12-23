package threet.coffee.catalog.controller;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import threet.coffee.catalog.service.ProductImageService;

@RestController
@RequestMapping("/api/products/{id}/image")
public class ProductImageController {

    private final ProductImageService service;

    public ProductImageController(ProductImageService service) {
        this.service = service;
    }

    /** Admin only (see SecurityConfig). Stores the image and points the product at it. */
    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> upload(@PathVariable Long id, @RequestParam("file") MultipartFile file) throws IOException {
        return Map.of("imageUrl", service.store(id, file.getBytes()));
    }

    @DeleteMapping
    public ResponseEntity<Void> remove(@PathVariable Long id) {
        service.remove(id);
        return ResponseEntity.noContent().build();
    }

    /** Public, like the rest of the catalog. The URL carries a version, so it can be cached for a long time. */
    @GetMapping
    public ResponseEntity<byte[]> image(@PathVariable Long id) {
        return service.find(id)
                .map(image -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(image.getContentType()))
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                        .header("X-Content-Type-Options", "nosniff")
                        .header("Content-Security-Policy", "default-src 'none'; sandbox")
                        .body(image.getData()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
