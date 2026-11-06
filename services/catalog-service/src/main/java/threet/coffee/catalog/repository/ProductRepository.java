package threet.coffee.catalog.repository;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import threet.coffee.catalog.entity.Product;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("""
        SELECT p FROM Product p JOIN FETCH p.category c
        WHERE p.available = true
          AND (:categorySlug IS NULL OR c.slug = :categorySlug)
          AND (:q IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%'))
                          OR LOWER(p.description) LIKE LOWER(CONCAT('%', :q, '%')))
        ORDER BY c.displayOrder ASC, p.displayOrder ASC, p.id ASC
        """)
    List<Product> search(@Param("categorySlug") String categorySlug,
                         @Param("q") String q);

    @Query("""
        SELECT p FROM Product p JOIN FETCH p.category c
        WHERE p.available = true
          AND (:categorySlug IS NULL OR c.slug = :categorySlug)
          AND (:q IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%'))
                          OR LOWER(p.description) LIKE LOWER(CONCAT('%', :q, '%')))
        """)
    Page<Product> searchPaged(@Param("categorySlug") String categorySlug,
                              @Param("q") String q,
                              Pageable pageable);
}
