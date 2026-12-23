package threet.coffee.catalog.controller;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import threet.coffee.catalog.config.AuthUser;
import threet.coffee.catalog.dto.CatalogDtos.*;
import threet.coffee.catalog.service.CatalogService;

@RestController
@RequestMapping("/api")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    // ==========================================
    // CATEGORY ENDPOINTS
    // ==========================================

    @GetMapping("/categories")
    public List<CategoryDto> categories() {
        return catalogService.listCategories();
    }

    @GetMapping("/categories/{id}")
    public CategoryDto category(@PathVariable Long id) {
        return catalogService.getCategory(id);
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryDto createCategory(@Valid @RequestBody CreateCategoryRequest req) {
        return catalogService.createCategory(req);
    }

    @PutMapping("/categories/{id}")
    public CategoryDto updateCategory(@PathVariable Long id, @Valid @RequestBody UpdateCategoryRequest req) {
        return catalogService.updateCategory(id, req);
    }

    @DeleteMapping("/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCategory(@PathVariable Long id) {
        catalogService.deleteCategory(id);
    }

    // ==========================================
    // PRODUCT ENDPOINTS
    // ==========================================

    @GetMapping("/products")
    public ProductPageResponse products(
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "default") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return catalogService.listProducts(category, q, sort, page, Math.min(size, 100));
    }

    @GetMapping("/products/admin")
    public ProductPageResponse adminProducts(
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Boolean available,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalogService.listAdminProducts(category, q, available, page, Math.min(size, 100));
    }

    @GetMapping("/products/{id}")
    public ProductDetailDto productById(@PathVariable Long id) {
        return catalogService.getProduct(id);
    }

    @GetMapping("/products/{id}/related")
    public List<ProductDto> relatedProducts(@PathVariable Long id, @RequestParam(defaultValue = "4") int limit) {
        return catalogService.relatedProducts(id, limit);
    }

    @GetMapping("/products/slug/{slug}")
    public ProductDetailDto productBySlug(@PathVariable String slug) {
        return catalogService.getProductBySlug(slug);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductDetailDto createProduct(@Valid @RequestBody CreateProductRequest req) {
        return catalogService.createProduct(req);
    }

    @PutMapping("/products/{id}")
    public ProductDetailDto updateProduct(@PathVariable Long id, @Valid @RequestBody UpdateProductRequest req) {
        return catalogService.updateProduct(id, req);
    }

    @PatchMapping("/products/{id}/availability")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void toggleProductAvailability(@PathVariable Long id, @RequestBody AvailabilityRequest req) {
        catalogService.toggleAvailability(id, req.available());
    }

    @DeleteMapping("/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProduct(@PathVariable Long id) {
        catalogService.deleteProduct(id);
    }

    // ==========================================
    // REVIEW ENDPOINTS
    // ==========================================

    @GetMapping("/reviews/product/{productId}")
    public ReviewPageResponse reviews(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return catalogService.listReviews(productId, page, size);
    }

    @GetMapping("/reviews/product/{productId}/summary")
    public RatingSummaryDto ratingSummary(@PathVariable Long productId) {
        return catalogService.getRatingSummary(productId);
    }

    @GetMapping("/reviews/eligibility/{productId}")
    public java.util.Map<String, Boolean> reviewEligibility(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable Long productId) {
        return java.util.Map.of("canReview", user != null && catalogService.reviewableOrderId(user.id(), productId).isPresent());
    }

    @PostMapping("/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewDto createReview(
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody CreateReviewRequest req) {
        Long userId = user != null ? user.id() : 1L;
        String userName = user != null && user.name() != null ? user.name() : "Khách hàng";
        // Checked before the transaction opens so the order-service call never holds a database connection.
        Long orderId = catalogService.reviewableOrderId(userId, req.productId()).orElseThrow(() ->
                new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Bạn chỉ có thể đánh giá món đã mua và nhận hàng, mỗi lần mua một đánh giá."));
        return catalogService.createReview(userId, userName, orderId, req);
    }

    @PutMapping("/reviews/{id}")
    public ReviewDto updateReview(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable Long id,
            @Valid @RequestBody UpdateReviewRequest req) {
        return catalogService.updateReview(id, user != null ? user.id() : null, req);
    }

    @DeleteMapping("/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReview(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable Long id) {
        Long userId = user != null ? user.id() : null;
        boolean isAdmin = user != null && user.roles() != null && user.roles().contains("ADMIN");
        catalogService.deleteReview(id, userId, isAdmin);
    }
}
