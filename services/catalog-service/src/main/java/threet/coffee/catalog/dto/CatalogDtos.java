package threet.coffee.catalog.dto;

import java.util.List;

public final class CatalogDtos {

    public record CategoryDto(long id, String name, String slug) {}

    public record ProductDto(
            long id,
            String categoryName,
            String categorySlug,
            String name,
            String slug,
            String description,
            int price,
            String imageUrl,
            boolean available
    ) {}

    public record ProductPageResponse(
            List<ProductDto> content,
            long totalElements,
            int page,
            int size,
            int totalPages
    ) {}

    private CatalogDtos() {}
}
