package threet.coffee.catalog.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public final class CatalogDtos {

    public record CategoryDto(long id, String name, String slug, int displayOrder, long productCount) {}

    public record CreateCategoryRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 100) String slug,
            Integer displayOrder
    ) {}

    public record UpdateCategoryRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 100) String slug,
            Integer displayOrder
    ) {}

    public record ProductDto(
            long id,
            long categoryId,
            String categoryName,
            String categorySlug,
            String name,
            String slug,
            String description,
            int price,
            String imageUrl,
            boolean available,
            int displayOrder
    ) {}

    public record ProductDetailDto(
            long id,
            long categoryId,
            String categoryName,
            String categorySlug,
            String name,
            String slug,
            String description,
            int price,
            String imageUrl,
            boolean available,
            int displayOrder,
            double averageRating,
            long totalReviews
    ) {}

    public record CreateProductRequest(
            @NotNull Long categoryId,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 200) String slug,
            String description,
            @Min(0) int price,
            String imageUrl,
            Boolean available,
            Integer displayOrder
    ) {}

    public record UpdateProductRequest(
            @NotNull Long categoryId,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 200) String slug,
            String description,
            @Min(0) int price,
            String imageUrl,
            Boolean available,
            Integer displayOrder
    ) {}

    public record AvailabilityRequest(boolean available) {}

    public record ProductPageResponse(
            List<ProductDto> content,
            long totalElements,
            int page,
            int size,
            int totalPages
    ) {}

    public record ReviewDto(
            Long id,
            Long productId,
            Long userId,
            String userName,
            int rating,
            String comment,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}

    public record CreateReviewRequest(
            @NotNull Long productId,
            @Min(1) @Max(5) int rating,
            @Size(max = 1000) String comment
    ) {}

    public record UpdateReviewRequest(
            @Min(1) @Max(5) int rating,
            @Size(max = 1000) String comment
    ) {}

    public record RatingSummaryDto(
            Long productId,
            double averageRating,
            long totalReviews
    ) {}

    public record ReviewPageResponse(
            List<ReviewDto> content,
            long totalElements,
            int page,
            int size,
            int totalPages
    ) {}

    public record MessageResponse(String message) {}

    private CatalogDtos() {}
}
