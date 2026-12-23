package threet.coffee.catalog.repository;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import threet.coffee.catalog.entity.Review;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    List<Review> findByProductIdOrderByCreatedAtDesc(Long productId);

    Page<Review> findByProductIdOrderByCreatedAtDesc(Long productId, Pageable pageable);

    @Query("SELECT COALESCE(AVG(r.rating), 0.0) FROM Review r WHERE r.productId = :productId")
    Double getAverageRating(@Param("productId") Long productId);

    long countByProductId(Long productId);

    @Query("SELECT r.orderId FROM Review r WHERE r.userId = :userId AND r.productId = :productId AND r.orderId IS NOT NULL")
    List<Long> findReviewedOrderIds(@Param("userId") Long userId, @Param("productId") Long productId);
}
