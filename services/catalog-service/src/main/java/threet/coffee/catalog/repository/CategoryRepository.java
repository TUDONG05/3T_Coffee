package threet.coffee.catalog.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import threet.coffee.catalog.entity.Category;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findAllByOrderByDisplayOrderAsc();
}
