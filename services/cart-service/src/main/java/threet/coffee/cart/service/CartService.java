package threet.coffee.cart.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import threet.coffee.cart.entity.CartItem;
import threet.coffee.cart.repository.CartRepository;

@Service
public class CartService {
    private final CartRepository repository;
    private final JdbcTemplate jdbc;
    private final CartDependencies dependencies;
    public CartService(CartRepository repository, JdbcTemplate jdbc, CartDependencies dependencies) {
        this.repository = repository; this.jdbc = jdbc; this.dependencies = dependencies;
    }
    public record Item(long id, long productId, String name, long price, String imageUrl, String categoryName, int quantity, String options, boolean available) {}
    public record Cart(List<Item> items, long subtotal, long shippingFee, long totalAmount, int productCount) {}

    // One row per owner serializes first inserts, quantity updates and checkout cleanup.
    private void lock(long user) {
        jdbc.update("INSERT INTO cart_owners (user_id) VALUES (?) ON DUPLICATE KEY UPDATE user_id = user_id", user);
        jdbc.queryForObject("SELECT user_id FROM cart_owners WHERE user_id = ? FOR UPDATE", Long.class, user);
    }
    private ResponseStatusException bad(String detail) { return new ResponseStatusException(HttpStatus.CONFLICT, detail); }
    private String text(JsonNode p, String key) { return p.path(key).isNull() ? null : p.path(key).asText(); }
    private JsonNode usable(long productId) {
        JsonNode p = dependencies.product(productId);
        if (!p.path("available").asBoolean() || !p.path("price").canConvertToLong() || p.path("price").asLong() <= 0) throw bad("Sản phẩm đã ngừng phục vụ hoặc giá chưa hợp lệ.");
        return p;
    }
    @Transactional
    public Cart get(long user) {
        lock(user);
        return view(user);
    }
    private Cart view(long user) {
        Map<Long, JsonNode> products = new HashMap<>();
        List<Item> result = new ArrayList<>();
        for (CartItem row : repository.findByUserIdOrderByIdAsc(user)) {
            JsonNode p;
            try { p = products.computeIfAbsent(row.productId, dependencies::product); }
            catch (ResponseStatusException e) {
                if (e.getStatusCode().value() != 404) throw e;
                p = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("name", "Sản phẩm không còn tồn tại").put("available", false).put("price", 0);
            }
            result.add(new Item(row.id, row.productId, text(p, "name"), p.path("price").asLong(), text(p, "imageUrl"), text(p, "categoryName"), row.quantity, row.options, p.path("available").asBoolean()));
        }
        long subtotal = result.stream().filter(Item::available).mapToLong(i -> i.price * i.quantity).sum();
        boolean hasItems = result.stream().anyMatch(Item::available);
        long shipping = !hasItems || subtotal >= 200000 ? 0 : 15000;
        return new Cart(result, subtotal, shipping, subtotal + shipping, (int) result.stream().map(Item::productId).distinct().count());
    }
    @Transactional
    public void add(long user, long productId, int quantity, String options) {
        usable(productId);
        lock(user);
        String normalized = options == null ? "" : options.trim();
        CartItem row = repository.findByUserIdOrderByIdAsc(user).stream().filter(i -> i.productId == productId && i.options.equals(normalized)).findFirst().orElse(null);
        if (row == null) {
            if (repository.findByUserIdOrderByIdAsc(user).size() >= 100) throw bad("Giỏ hàng tối đa 100 dòng sản phẩm.");
            row = new CartItem(); row.userId = user; row.productId = productId; row.options = normalized;
            try { row.optionsHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8))); }
            catch (Exception e) { throw new IllegalStateException(e); }
        }
        if (row.quantity + quantity > 99) throw bad("Số lượng tối đa cho mỗi dòng là 99.");
        row.quantity += quantity; repository.save(row);
    }
    @Transactional
    public void update(long user, long id, int quantity) {
        lock(user);
        CartItem row = owned(user, id);
        usable(row.productId); row.quantity = quantity;
        repository.save(row);
    }
    private CartItem owned(long user, long id) {
        return repository.findById(id).filter(i -> i.userId == user).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm trong giỏ."));
    }
    @Transactional
    public void remove(long user, long id) { lock(user); repository.delete(owned(user, id)); }
    @Transactional
    public void clear(long user) { lock(user); repository.deleteAll(repository.findByUserIdOrderByIdAsc(user)); }

    @Transactional
    public void consume(long user, long orderId, String bearer) {
        JsonNode order = dependencies.order(orderId, bearer);
        if (order.path("userId").asLong(-1) != user || order.path("id").asLong(-1) != orderId) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        lock(user);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM cart_consumed_orders WHERE order_id = ?", Integer.class, orderId) > 0) return;
        var rows = repository.findByUserIdOrderByIdAsc(user);
        for (JsonNode item : order.path("items")) {
            String options = item.path("options").isNull() ? "" : item.path("options").asText("").trim();
            for (CartItem row : rows) {
                if (row.productId == item.path("productId").asLong() && row.options.equals(options)) row.quantity = Math.max(0, row.quantity - Math.max(0, item.path("quantity").asInt()));
            }
        }
        for (CartItem row : rows) { if (row.quantity == 0) repository.delete(row); else repository.save(row); }
        jdbc.update("INSERT INTO cart_consumed_orders (order_id, user_id) VALUES (?, ?)", orderId, user);
    }
}
