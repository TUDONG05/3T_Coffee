package threet.coffee.catalog.exception;

public class CategoryNotFoundException extends RuntimeException {
    public CategoryNotFoundException(String message) {
        super(message);
    }
    public CategoryNotFoundException(Long id) {
        super("Không tìm thấy danh mục với mã: " + id);
    }
}
