package threet.coffee.catalog.service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.catalog.dto.CatalogDtos.*;
import threet.coffee.catalog.entity.Category;
import threet.coffee.catalog.entity.Product;
import threet.coffee.catalog.client.OrderClient;
import threet.coffee.catalog.entity.Review;
import threet.coffee.catalog.exception.CatalogConflictException;
import threet.coffee.catalog.exception.CategoryNotFoundException;
import threet.coffee.catalog.exception.ProductNotFoundException;
import threet.coffee.catalog.repository.CategoryRepository;
import threet.coffee.catalog.repository.ProductImageRepository;
import threet.coffee.catalog.repository.ProductRepository;
import threet.coffee.catalog.repository.ReviewRepository;

@Service
public class CatalogService {

    private static final Pattern NONLATIN = Pattern.compile("[^\\w-]");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s]");

    static final java.time.Duration REVIEW_EDIT_WINDOW = java.time.Duration.ofDays(7);

    private final CategoryRepository categoryRepo;
    private final ProductRepository productRepo;
    private final ReviewRepository reviewRepo;
    private final ProductImageRepository imageRepo;

    private final OrderClient orderClient;

    public CatalogService(CategoryRepository categoryRepo, ProductRepository productRepo, ReviewRepository reviewRepo,
                          ProductImageRepository imageRepo, OrderClient orderClient) {
        this.imageRepo = imageRepo;
        this.orderClient = orderClient;
        this.categoryRepo = categoryRepo;
        this.productRepo = productRepo;
        this.reviewRepo = reviewRepo;
    }

    // ==========================================
    // CATEGORY METHODS
    // ==========================================

    @Transactional(readOnly = true)
    public List<CategoryDto> listCategories() {
        return categoryRepo.findAllByOrderByDisplayOrderAsc().stream()
                .map(c -> new CategoryDto(
                        c.getId(),
                        c.getName(),
                        c.getSlug(),
                        c.getDisplayOrder(),
                        productRepo.countByCategoryId(c.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoryDto getCategory(Long id) {
        Category c = categoryRepo.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));
        return new CategoryDto(c.getId(), c.getName(), c.getSlug(), c.getDisplayOrder(), productRepo.countByCategoryId(c.getId()));
    }

    @Transactional
    public CategoryDto createCategory(CreateCategoryRequest req) {
        String name = req.name().trim();
        String slug = (req.slug() == null || req.slug().isBlank())
                ? toSlug(name)
                : toSlug(req.slug());

        if (categoryRepo.existsBySlugIgnoreCase(slug)) {
            slug = slug + "-" + System.currentTimeMillis() % 1000;
        }

        int order = req.displayOrder() != null ? req.displayOrder() : (int) (categoryRepo.count() + 1);
        Category category = new Category(name, slug, order);
        category = categoryRepo.save(category);
        return new CategoryDto(category.getId(), category.getName(), category.getSlug(), category.getDisplayOrder(), 0);
    }

    @Transactional
    public CategoryDto updateCategory(Long id, UpdateCategoryRequest req) {
        Category category = categoryRepo.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));

        String name = req.name().trim();
        category.setName(name);

        if (req.slug() != null && !req.slug().isBlank()) {
            String newSlug = toSlug(req.slug());
            if (!newSlug.equalsIgnoreCase(category.getSlug()) && categoryRepo.existsBySlugIgnoreCase(newSlug)) {
                throw new CatalogConflictException("Đường dẫn slug danh mục '" + newSlug + "' đã tồn tại.");
            }
            category.setSlug(newSlug);
        }

        if (req.displayOrder() != null) {
            category.setDisplayOrder(req.displayOrder());
        }

        category = categoryRepo.save(category);
        return new CategoryDto(category.getId(), category.getName(), category.getSlug(), category.getDisplayOrder(), productRepo.countByCategoryId(category.getId()));
    }

    @Transactional
    public void deleteCategory(Long id) {
        Category category = categoryRepo.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));

        long count = productRepo.countByCategoryId(id);
        if (count > 0) {
            throw new CatalogConflictException("Không thể xóa danh mục '" + category.getName() + "' vì đang có " + count + " sản phẩm.");
        }
        categoryRepo.delete(category);
    }

    // ==========================================
    // PRODUCT METHODS
    // ==========================================

    @Transactional(readOnly = true)
    public ProductPageResponse listProducts(String categorySlug, String q, String sort, int page, int size) {
        String catParam = isBlank(categorySlug) ? null : categorySlug.trim();
        String qParam   = literalSearch(q);
        size = Math.min(size, 100);

        Sort jpaSort = switch (sort == null ? "" : sort) {
            case "price-asc"  -> Sort.by(Sort.Direction.ASC,  "price").and(Sort.by("id"));
            case "price-desc" -> Sort.by(Sort.Direction.DESC, "price").and(Sort.by("id"));
            case "name-asc"   -> Sort.by(Sort.Direction.ASC,  "name").and(Sort.by("id"));
            default           -> Sort.by(Sort.Direction.ASC, "category.displayOrder")
                                     .and(Sort.by(Sort.Direction.ASC, "displayOrder"))
                                     .and(Sort.by(Sort.Direction.ASC, "id"));
        };

        Page<Product> result = productRepo.searchPaged(catParam, qParam,
                PageRequest.of(page, size, jpaSort));

        return new ProductPageResponse(
                result.getContent().stream().map(CatalogService::toDto).toList(),
                result.getTotalElements(),
                result.getNumber(),
                result.getSize(),
                result.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public ProductPageResponse listAdminProducts(String categorySlug, String q, Boolean available, int page, int size) {
        String catParam = isBlank(categorySlug) ? null : categorySlug.trim();
        String qParam   = literalSearch(q);
        size = Math.min(size, 100);

        Sort jpaSort = Sort.by(Sort.Direction.ASC, "category.displayOrder")
                .and(Sort.by(Sort.Direction.ASC, "displayOrder"))
                .and(Sort.by(Sort.Direction.ASC, "id"));

        Page<Product> result = productRepo.searchAdmin(catParam, qParam, available, PageRequest.of(page, size, jpaSort));

        return new ProductPageResponse(
                result.getContent().stream().map(CatalogService::toDto).toList(),
                result.getTotalElements(),
                result.getNumber(),
                result.getSize(),
                result.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public ProductDetailDto getProduct(Long id) {
        Product p = productRepo.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        double avg = Math.round(reviewRepo.getAverageRating(p.getId()) * 10.0) / 10.0;
        long total = reviewRepo.countByProductId(p.getId());
        return toDetailDto(p, avg, total);
    }

    @Transactional(readOnly = true)
    public ProductDetailDto getProductBySlug(String slug) {
        Product p = productRepo.findBySlug(slug)
                .orElseThrow(() -> new ProductNotFoundException("Không tìm thấy sản phẩm với đường dẫn: " + slug));
        double avg = Math.round(reviewRepo.getAverageRating(p.getId()) * 10.0) / 10.0;
        long total = reviewRepo.countByProductId(p.getId());
        return toDetailDto(p, avg, total);
    }

    /** Other products on sale in the same category, in menu order. */
    @Transactional(readOnly = true)
    public List<ProductDto> relatedProducts(Long id, int limit) {
        Product product = productRepo.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
        int size = Math.max(1, Math.min(limit, 8));
        return productRepo.findRelated(product.getCategory().getId(), id, PageRequest.of(0, size)).stream()
                .map(CatalogService::toDto)
                .toList();
    }

    @Transactional
    public ProductDetailDto createProduct(CreateProductRequest req) {
        Category category = categoryRepo.findById(req.categoryId())
                .orElseThrow(() -> new CategoryNotFoundException(req.categoryId()));

        String name = req.name().trim();
        String slug = (req.slug() == null || req.slug().isBlank())
                ? toSlug(name)
                : toSlug(req.slug());

        if (productRepo.existsBySlugIgnoreCase(slug)) {
            slug = slug + "-" + System.currentTimeMillis() % 10000;
        }

        boolean available = req.available() == null || req.available();
        int displayOrder = req.displayOrder() != null ? req.displayOrder() : 0;

        Product p = new Product(category, name, slug, req.description(), req.price(), req.imageUrl(), available, displayOrder);
        p = productRepo.save(p);
        return toDetailDto(p, 0.0, 0);
    }

    @Transactional
    public ProductDetailDto updateProduct(Long id, UpdateProductRequest req) {
        Product p = productRepo.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));

        if (!p.getCategory().getId().equals(req.categoryId())) {
            Category newCategory = categoryRepo.findById(req.categoryId())
                    .orElseThrow(() -> new CategoryNotFoundException(req.categoryId()));
            p.setCategory(newCategory);
        }

        p.setName(req.name().trim());
        if (req.slug() != null && !req.slug().isBlank()) {
            String newSlug = toSlug(req.slug());
            if (!newSlug.equalsIgnoreCase(p.getSlug()) && productRepo.existsBySlugIgnoreCase(newSlug)) {
                throw new CatalogConflictException("Đường dẫn slug sản phẩm '" + newSlug + "' đã tồn tại.");
            }
            p.setSlug(newSlug);
        }

        p.setDescription(req.description());
        p.setPrice(req.price());
        p.setImageUrl(req.imageUrl());
        // Pointing the product at some other URL leaves an unused uploaded image behind; drop it.
        if (!ProductImageService.isStoredImageUrl(id, req.imageUrl())) imageRepo.deleteById(id);
        if (req.available() != null) {
            p.setAvailable(req.available());
        }
        if (req.displayOrder() != null) {
            p.setDisplayOrder(req.displayOrder());
        }

        p = productRepo.save(p);
        double avg = Math.round(reviewRepo.getAverageRating(p.getId()) * 10.0) / 10.0;
        long total = reviewRepo.countByProductId(p.getId());
        return toDetailDto(p, avg, total);
    }

    @Transactional
    public void toggleAvailability(Long id, boolean available) {
        Product p = productRepo.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        p.setAvailable(available);
        productRepo.save(p);
    }

    @Transactional
    public void deleteProduct(Long id) {
        Product p = productRepo.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
        productRepo.delete(p);
    }

    // ==========================================
    // REVIEW METHODS
    // ==========================================

    @Transactional(readOnly = true)
    public ReviewPageResponse listReviews(Long productId, int page, int size) {
        Page<Review> result = reviewRepo.findByProductIdOrderByCreatedAtDesc(
                productId, PageRequest.of(page, Math.min(size, 50)));

        return new ReviewPageResponse(
                result.getContent().stream().map(CatalogService::toReviewDto).toList(),
                result.getTotalElements(),
                result.getNumber(),
                result.getSize(),
                result.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public RatingSummaryDto getRatingSummary(Long productId) {
        if (!productRepo.existsById(productId)) {
            throw new ProductNotFoundException(productId);
        }
        double avg = Math.round(reviewRepo.getAverageRating(productId) * 10.0) / 10.0;
        long total = reviewRepo.countByProductId(productId);
        return new RatingSummaryDto(productId, avg, total);
    }

    /**
     * The completed order whose purchase of the product has not been reviewed yet, if any.
     * Each purchase can be reviewed once. Calls order-service, so keep it outside transactions.
     */
    public java.util.Optional<Long> reviewableOrderId(Long userId, Long productId) {
        if (userId == null) return java.util.Optional.empty();
        List<Long> completed = orderClient.completedOrderIds(userId, productId);
        if (completed.isEmpty()) return java.util.Optional.empty();
        java.util.Set<Long> reviewed = new java.util.HashSet<>(reviewRepo.findReviewedOrderIds(userId, productId));
        return completed.stream().filter(id -> !reviewed.contains(id)).findFirst();
    }

    @Transactional
    public ReviewDto createReview(Long userId, String userName, Long orderId, CreateReviewRequest req) {
        if (!productRepo.existsById(req.productId())) {
            throw new ProductNotFoundException(req.productId());
        }

        if (userName == null || userName.isBlank()) {
            userName = "Khách hàng #" + userId;
        }

        Review review = new Review(req.productId(), userId, orderId, userName.trim(), req.rating(),
                req.comment() != null ? req.comment().trim() : "");
        try {
            review = reviewRepo.saveAndFlush(review);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new CatalogConflictException("Bạn đã đánh giá món này cho lần mua đó rồi.");
        }
        return toReviewDto(review);
    }

    /** Reviewers may change their own review for {@link #REVIEW_EDIT_WINDOW} after posting it. */
    @Transactional
    public ReviewDto updateReview(Long reviewId, Long currentUserId, UpdateReviewRequest req) {
        Review review = reviewRepo.findById(reviewId).orElseThrow(() ->
                new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá."));
        if (currentUserId == null || !review.getUserId().equals(currentUserId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền sửa đánh giá của người khác.");
        }
        if (review.getCreatedAt().plus(REVIEW_EDIT_WINDOW).isBefore(java.time.LocalDateTime.now())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Đã quá 7 ngày nên không thể sửa đánh giá này.");
        }
        review.setRating(req.rating());
        review.setComment(req.comment() != null ? req.comment().trim() : "");
        review.setUpdatedAt(java.time.LocalDateTime.now());
        return toReviewDto(review);
    }


    @Transactional
    public void deleteReview(Long reviewId, Long currentUserId, boolean isAdmin) {
        Review review = reviewRepo.findById(reviewId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đánh giá: " + reviewId));

        if (!isAdmin && !review.getUserId().equals(currentUserId)) {
            throw new CatalogConflictException("Bạn không có quyền xóa đánh giá của người khác.");
        }
        reviewRepo.delete(review);
    }

    // ==========================================
    // HELPERS & MAPPERS
    // ==========================================

    public static ProductDto toDto(Product p) {
        return new ProductDto(
                p.getId(),
                p.getCategory().getId(),
                p.getCategory().getName(),
                p.getCategory().getSlug(),
                p.getName(),
                p.getSlug(),
                p.getDescription(),
                p.getPrice(),
                p.getImageUrl(),
                p.isAvailable(),
                p.getDisplayOrder()
        );
    }

    private static ProductDetailDto toDetailDto(Product p, double avgRating, long totalReviews) {
        return new ProductDetailDto(
                p.getId(),
                p.getCategory().getId(),
                p.getCategory().getName(),
                p.getCategory().getSlug(),
                p.getName(),
                p.getSlug(),
                p.getDescription(),
                p.getPrice(),
                p.getImageUrl(),
                p.isAvailable(),
                p.getDisplayOrder(),
                avgRating,
                totalReviews
        );
    }

    private static ReviewDto toReviewDto(Review r) {
        return new ReviewDto(
                r.getId(),
                r.getProductId(),
                r.getUserId(),
                r.getUserName(),
                r.getRating(),
                r.getComment(),
                r.getCreatedAt(),
                r.getUpdatedAt()
        );
    }

    public static String toSlug(String input) {
        if (input == null) return "";
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        String noAccent = normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        String nowhitespace = WHITESPACE.matcher(noAccent.trim()).replaceAll("-");
        String slug = NONLATIN.matcher(nowhitespace).replaceAll("");
        return slug.toLowerCase(Locale.ENGLISH).replaceAll("-+", "-");
    }

    private static String literalSearch(String query) {
        if (isBlank(query)) return null;
        // Preserve the database's case/accent matching while treating LIKE metacharacters literally.
        return query.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
