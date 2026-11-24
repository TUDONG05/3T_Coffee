package threet.coffee.cart.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import threet.coffee.cart.entity.CartItem;

public interface CartRepository extends JpaRepository<CartItem, Long> {
    List<CartItem> findByUserIdOrderByIdAsc(Long userId);
}
