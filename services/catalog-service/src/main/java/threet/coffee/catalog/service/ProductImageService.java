package threet.coffee.catalog.service;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.catalog.entity.ProductImage;
import threet.coffee.catalog.exception.ProductNotFoundException;
import threet.coffee.catalog.repository.ProductImageRepository;
import threet.coffee.catalog.repository.ProductRepository;

@Service
public class ProductImageService {

    private final ProductRepository products;
    private final ProductImageRepository images;

    public ProductImageService(ProductRepository products, ProductImageRepository images) {
        this.products = products;
        this.images = images;
    }

    /** The URL a stored image is served from; the version query string defeats browser caches after a replacement. */
    public static String urlFor(long productId, long version) {
        return "/api/products/" + productId + "/image?v=" + version;
    }

    public static boolean isStoredImageUrl(Long productId, String url) {
        return url != null && url.startsWith("/api/products/" + productId + "/image");
    }

    @Transactional
    public String store(Long productId, byte[] bytes) {
        String type = ProductImageFile.detect(bytes);
        var product = products.findById(productId).orElseThrow(() -> new ProductNotFoundException(productId));
        ProductImage image = images.findById(productId).orElse(null);
        if (image == null) image = new ProductImage(productId, type, bytes);
        else { image.setContentType(type); image.setData(bytes); }
        images.save(image);
        String url = urlFor(productId, System.currentTimeMillis());
        product.setImageUrl(url);
        products.save(product);
        return url;
    }

    @Transactional
    public void remove(Long productId) {
        var product = products.findById(productId).orElseThrow(() -> new ProductNotFoundException(productId));
        images.deleteById(productId);
        if (isStoredImageUrl(productId, product.getImageUrl())) {
            product.setImageUrl(null);
            products.save(product);
        }
    }

    @Transactional(readOnly = true)
    public Optional<ProductImage> find(Long productId) {
        return images.findById(productId);
    }
}
