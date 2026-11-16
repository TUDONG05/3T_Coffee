package threet.coffee.catalog.service;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.catalog.dto.CatalogDtos.CategoryDto;
import threet.coffee.catalog.dto.CatalogDtos.ProductDto;
import threet.coffee.catalog.dto.CatalogDtos.ProductPageResponse;
import threet.coffee.catalog.entity.Product;
import threet.coffee.catalog.repository.CategoryRepository;
import threet.coffee.catalog.repository.ProductRepository;

@Service
public class CatalogService {

    private final CategoryRepository categoryRepo;
    private final ProductRepository productRepo;

    public CatalogService(CategoryRepository categoryRepo, ProductRepository productRepo) {
        this.categoryRepo = categoryRepo;
        this.productRepo = productRepo;
    }

    @Transactional(readOnly = true)
    public List<CategoryDto> listCategories() {
        return categoryRepo.findAllByOrderByDisplayOrderAsc().stream()
                .map(c -> new CategoryDto(c.getId(), c.getName(), c.getSlug()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductPageResponse listProducts(String categorySlug, String q, String sort, int page, int size) {
        String catParam = isBlank(categorySlug) ? null : categorySlug.trim();
        String qParam   = isBlank(q) ? null : q.trim();
        size = Math.min(size, 100);

        Sort jpaSort = switch (sort == null ? "" : sort) {
            case "price-asc"  -> Sort.by(Sort.Direction.ASC,  "price");
            case "price-desc" -> Sort.by(Sort.Direction.DESC, "price");
            case "name-asc"   -> Sort.by(Sort.Direction.ASC,  "name");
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
    public ProductDto getProductById(long id) {
        Product product = productRepo.findById(id)
                .filter(Product::isAvailable)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Product not found"));
        return toDto(product);
    }

    private static ProductDto toDto(Product p) {
        return new ProductDto(
                p.getId(),
                p.getCategory().getName(),
                p.getCategory().getSlug(),
                p.getName(),
                p.getSlug(),
                p.getDescription(),
                p.getPrice(),
                p.getImageUrl(),
                p.isAvailable()
        );
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
