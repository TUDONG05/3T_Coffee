package threet.coffee.catalog.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import threet.coffee.catalog.entity.ProductImage;

public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {
}
