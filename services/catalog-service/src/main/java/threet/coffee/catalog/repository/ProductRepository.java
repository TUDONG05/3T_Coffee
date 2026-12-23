package threet.coffee.catalog.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import threet.coffee.catalog.entity.Product;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("""
        SELECT p FROM Product p JOIN FETCH p.category c
        WHERE p.available = true AND c.id = :categoryId AND p.id <> :excludeId
        ORDER BY p.displayOrder ASC, p.id ASC
        """)
    List<Product> findRelated(@Param("categoryId") Long categoryId,
                              @Param("excludeId") Long excludeId,
                              Pageable pageable);

    @Query("""
        SELECT p FROM Product p JOIN FETCH p.category c
        WHERE p.available = true
          AND (:categorySlug IS NULL OR c.slug = :categorySlug)
          AND (:q IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!'
                          OR LOWER(p.description) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!')
        ORDER BY c.displayOrder ASC, p.displayOrder ASC, p.id ASC
        """)
    List<Product> search(@Param("categorySlug") String categorySlug,
                         @Param("q") String q);

    @Query("""
        SELECT p FROM Product p JOIN FETCH p.category c
        WHERE p.available = true
          AND (:categorySlug IS NULL OR c.slug = :categorySlug)
          AND (:q IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!'
                          OR LOWER(p.description) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!')
        """)
    Page<Product> searchPaged(@Param("categorySlug") String categorySlug,
                              @Param("q") String q,
                              Pageable pageable);

    @Query("""
        SELECT p FROM Product p JOIN FETCH p.category c
        WHERE (:categorySlug IS NULL OR c.slug = :categorySlug)
          AND (:q IS NULL OR LOWER(p.name) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!'
                          OR LOWER(p.description) LIKE LOWER(CONCAT('%', :q, '%')) ESCAPE '!')
          AND (:available IS NULL OR p.available = :available)
        """)
    Page<Product> searchAdmin(@Param("categorySlug") String categorySlug,
                              @Param("q") String q,
                              @Param("available") Boolean available,
                              Pageable pageable);

    Optional<Product> findBySlug(String slug);

    boolean existsBySlugIgnoreCase(String slug);

    long countByCategoryId(Long categoryId);
}
