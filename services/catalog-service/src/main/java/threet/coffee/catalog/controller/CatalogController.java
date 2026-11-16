package threet.coffee.catalog.controller;

import java.util.List;
import org.springframework.web.bind.annotation.*;
import threet.coffee.catalog.dto.CatalogDtos.CategoryDto;
import threet.coffee.catalog.dto.CatalogDtos.ProductDto;
import threet.coffee.catalog.dto.CatalogDtos.ProductPageResponse;
import threet.coffee.catalog.service.CatalogService;

@RestController
@RequestMapping("/api")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/categories")
    public List<CategoryDto> categories() {
        return catalogService.listCategories();
    }

    @GetMapping("/products/{id}")
    public ProductDto productDetail(@PathVariable("id") long id) {
        return catalogService.getProductById(id);
    }

    @GetMapping("/products")
    public ProductPageResponse products(
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "default") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return catalogService.listProducts(category, q, sort, page, Math.min(size, 100));
    }
}
