package threet.coffee.chatbot.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import threet.coffee.chatbot.knowledge.KnowledgeService;
import threet.coffee.chatbot.rag.RagHttp;

/**
 * Read-only tools the admin assistant may call. Every call to another service forwards the admin's own bearer
 * token, so those services keep enforcing their normal ADMIN authorization; this class never holds extra rights.
 * Results are trimmed to the fields an operator needs and capped in size before they reach the model.
 */
@Component
public class AdminTools {
    static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_RESULT_CHARS = 12_000;
    private static final int PAGE_SIZE = 20;
    private static final java.time.ZoneId SHOP_ZONE = java.time.ZoneId.of("Asia/Ho_Chi_Minh");

    private final String orders, identity, payments, catalog;
    private final KnowledgeService knowledge;
    private final RagHttp http = new RagHttp(Duration.ofSeconds(8));

    public AdminTools(@Value("${app.services.order-url:http://localhost:8084}") String orders,
                      @Value("${app.services.identity-url:http://localhost:8081}") String identity,
                      @Value("${app.services.payment-url:http://localhost:8085}") String payments,
                      @Value("${app.services.catalog-url:http://localhost:8082}") String catalog,
                      KnowledgeService knowledge) {
        this.orders = RagHttp.base(orders);
        this.identity = RagHttp.base(identity);
        this.payments = RagHttp.base(payments);
        this.catalog = RagHttp.base(catalog);
        this.knowledge = knowledge;
    }

    /** Gemini function declarations. */
    public List<Map<String, Object>> declarations() {
        return List.of(
                tool("list_orders", "Liệt kê đơn hàng, mới nhất trước. Lọc theo trạng thái hoặc tìm theo mã đơn/tên/số điện thoại khách.",
                        props("status", str("Trạng thái đơn, ví dụ PENDING, CONFIRMED, PREPARING, COMPLETED, CANCELLED"),
                                "search", str("Mã đơn, tên khách hoặc số điện thoại"), "page", integer("Trang, bắt đầu từ 0")), List.of()),
                tool("get_revenue", "Doanh thu của quán trong khoảng ngày (đơn đã thanh toán và không bị hủy), kèm số đơn đã thanh toán và tổng số đơn. "
                                + "Luôn dùng công cụ này cho câu hỏi về doanh thu, không tự cộng từ danh sách đơn.",
                        props("period", str("Mốc thời gian quen thuộc: today, yesterday, this_week (từ thứ Hai), last_7_days, this_month, last_month. "
                                        + "Ưu tiên dùng khi có thể; nếu có thì bỏ qua from và to"),
                                "from", str("Từ ngày, định dạng yyyy-MM-dd. Bỏ trống: hôm nay"),
                                "to", str("Đến ngày (gồm cả ngày này), yyyy-MM-dd. Bỏ trống: bằng từ ngày, hoặc hôm nay nếu có từ ngày")), List.of()),
                tool("get_order", "Xem chi tiết một đơn hàng (món, địa chỉ giao, thanh toán). Cần orderId hoặc orderCode.",
                        props("orderId", integer("ID đơn"), "orderCode", str("Mã đơn, ví dụ ORD-20261223-ABC")), List.of()),
                tool("get_payment_status", "Xem giao dịch thanh toán mới nhất của một đơn hàng.",
                        props("orderId", integer("ID đơn")), List.of("orderId")),
                tool("search_products", "Tìm sản phẩm trong thực đơn (cả món đang tắt). Lọc theo từ khóa, danh mục, còn hàng hay không.",
                        props("q", str("Từ khóa tên món"), "category", str("Slug danh mục"),
                                "available", Map.of("type", "BOOLEAN", "description", "true: còn hàng, false: hết hàng"),
                                "page", integer("Trang, bắt đầu từ 0")), List.of()),
                tool("show_products", "Hiển thị thẻ sản phẩm kèm nút thêm vào giỏ cho người dùng. Dùng sau search_products khi giới thiệu hoặc gợi ý món; "
                                + "chỉ truyền tối đa 3 id món còn hàng lấy từ kết quả search_products.",
                        props("productIds", Map.of("type", "ARRAY", "items", Map.of("type", "INTEGER"), "description", "Danh sách id món cần hiển thị")),
                        List.of("productIds")),
                tool("list_categories", "Liệt kê danh mục và số sản phẩm mỗi danh mục.", Map.of(), List.of()),
                tool("list_users", "Tìm tài khoản người dùng theo email/tên, vai trò hoặc trạng thái.",
                        props("q", str("Email hoặc tên"), "role", str("USER hoặc ADMIN"), "status", str("Trạng thái tài khoản"),
                                "page", integer("Trang, bắt đầu từ 0")), List.of()),
                tool("get_product_reviews", "Xem đánh giá của khách về một sản phẩm.",
                        props("productId", integer("ID sản phẩm")), List.of("productId")),
                tool("search_knowledge", "Tra cứu nội dung tài liệu của quán (chính sách, hướng dẫn, thông tin chung) theo câu hỏi.",
                        props("q", str("Câu hỏi hoặc từ khóa cần tìm")), List.of("q")),
                tool("list_knowledge_docs", "Liệt kê tài liệu tri thức đã tải lên cho chatbot khách và trạng thái lập chỉ mục.",
                        props("q", str("Từ khóa tiêu đề")), List.of()));
    }

    public boolean knows(String name) {
        return declarations().stream().anyMatch(declaration -> declaration.get("name").equals(name));
    }

    /** Runs a tool and returns a JSON document for the model. Failures become an {"error": ...} document. */
    public JsonNode execute(String name, JsonNode args, String authorization) {
        ObjectNode out;
        try {
            if (authorization == null || !authorization.startsWith("Bearer ")) throw new IllegalStateException("Thiếu phiên đăng nhập quản trị.");
            Map<String, String> auth = Map.of("Authorization", authorization);
            JsonNode node = args == null || !args.isObject() ? JSON.createObjectNode() : args;
            out = switch (name) {
                case "list_orders" -> listOrders(node, auth);
                case "get_revenue" -> revenue(node, auth);
                case "get_order" -> getOrder(node, auth);
                case "get_payment_status" -> paymentStatus(node, auth);
                case "search_products" -> searchProducts(node, auth);
                case "list_categories" -> listCategories(auth);
                case "list_users" -> listUsers(node, auth);
                case "get_product_reviews" -> reviews(node, auth);
                case "search_knowledge" -> searchKnowledge(node);
                case "list_knowledge_docs" -> knowledgeDocs(node);
                default -> error("Công cụ không tồn tại.");
            };
        } catch (IllegalArgumentException | IllegalStateException ex) {
            out = error(ex.getMessage() == null ? "Không thực hiện được." : ex.getMessage());
        }
        if (out.toString().length() > MAX_RESULT_CHARS) return error("Kết quả quá lớn, hãy lọc hẹp hơn.");
        return out;
    }

    private ObjectNode listOrders(JsonNode args, Map<String, String> auth) {
        String url = orders + "/api/orders/admin?size=" + PAGE_SIZE + "&page=" + page(args)
                + opt("status", text(args, "status")) + opt("search", text(args, "search"));
        JsonNode body = call("Order", url, auth);
        ObjectNode out = JSON.createObjectNode();
        out.put("totalElements", body.path("totalElements").asLong());
        ArrayNode rows = out.putArray("orders");
        for (JsonNode o : body.path("content")) {
            ObjectNode row = rows.addObject();
            copy(o, row, "id", "orderCode", "customerName", "paymentMethod", "paymentStatus", "status", "totalAmount", "createdAt");
            row.put("itemCount", o.path("items").size());
        }
        return out;
    }

    private ObjectNode revenue(JsonNode args, Map<String, String> auth) {
        String period = text(args, "period");
        String range = period.isBlank() ? date("from", args) + date("to", args) : periodQuery(period);
        JsonNode body = call("Order", orders + "/api/orders/admin/revenue?" + range, auth);
        ObjectNode out = JSON.createObjectNode();
        copy(body, out, "from", "to", "timezone", "revenue", "paidOrders", "totalOrders");
        out.put("definition", "Doanh thu = tổng tiền các đơn đã thanh toán (PAID) và không bị hủy; totalOrders gồm mọi đơn tạo trong khoảng ngày.");
        return out;
    }

    private static String periodQuery(String period) {
        var range = periodRange(period, java.time.LocalDate.now(SHOP_ZONE));
        return "from=" + range[0] + "&to=" + range[1] + "&";
    }

    /** Inclusive [from, to] for a named period, so the model never has to do calendar arithmetic. */
    static java.time.LocalDate[] periodRange(String period, java.time.LocalDate today) {
        return switch (period) {
            case "today" -> new java.time.LocalDate[]{today, today};
            case "yesterday" -> new java.time.LocalDate[]{today.minusDays(1), today.minusDays(1)};
            case "this_week" -> new java.time.LocalDate[]{today.with(java.time.DayOfWeek.MONDAY), today};
            case "last_7_days" -> new java.time.LocalDate[]{today.minusDays(6), today};
            case "this_month" -> new java.time.LocalDate[]{today.withDayOfMonth(1), today};
            case "last_month" -> {
                var first = today.withDayOfMonth(1).minusMonths(1);
                yield new java.time.LocalDate[]{first, first.withDayOfMonth(first.lengthOfMonth())};
            }
            default -> throw new IllegalArgumentException("period phải là today, yesterday, this_week, last_7_days, this_month hoặc last_month.");
        };
    }

    private ObjectNode getOrder(JsonNode args, Map<String, String> auth) {
        long id = args.path("orderId").asLong(0);
        String code = text(args, "orderCode");
        if (id <= 0 && code.isBlank()) throw new IllegalArgumentException("Cần orderId hoặc orderCode.");
        JsonNode o = call("Order", orders + (id > 0 ? "/api/orders/" + id : "/api/orders/code/" + enc(code)), auth);
        ObjectNode out = JSON.createObjectNode();
        copy(o, out, "id", "orderCode", "customerName", "customerPhone", "shippingAddress", "paymentMethod", "paymentStatus",
                "status", "subtotal", "shippingFee", "totalAmount", "createdAt", "updatedAt");
        out.put("notes", cut(o.path("notes").asText(""), 300));
        ArrayNode items = out.putArray("items");
        for (JsonNode item : o.path("items")) {
            ObjectNode row = items.addObject();
            copy(item, row, "productId", "productName", "quantity", "unitPrice", "subtotal");
            row.put("options", cut(item.path("options").asText(""), 200));
        }
        return out;
    }

    private ObjectNode paymentStatus(JsonNode args, Map<String, String> auth) {
        long id = args.path("orderId").asLong(0);
        if (id <= 0) throw new IllegalArgumentException("Cần orderId hợp lệ.");
        JsonNode p = call("Payment", payments + "/api/payments/order/" + id, auth);
        ObjectNode out = JSON.createObjectNode();
        copy(p, out, "transactionCode", "orderCode", "status", "paymentMethod", "amount", "expiredAt", "paidAt", "createdAt");
        return out;
    }

    private ObjectNode searchProducts(JsonNode args, Map<String, String> auth) {
        String available = args.has("available") && args.get("available").isBoolean() ? "&available=" + args.get("available").asBoolean() : "";
        String url = catalog + "/api/products/admin?size=" + PAGE_SIZE + "&page=" + page(args)
                + opt("q", text(args, "q")) + opt("category", text(args, "category")) + available;
        JsonNode body = call("Catalog", url, auth);
        ObjectNode out = JSON.createObjectNode();
        out.put("totalElements", body.path("totalElements").asLong());
        ArrayNode rows = out.putArray("products");
        for (JsonNode p : body.path("content")) {
            ObjectNode row = rows.addObject();
            copy(p, row, "id", "name", "categoryName", "price", "available", "description");
            // Long image URLs would be cut mid-way by copy(); a card without an image is better than a broken one.
            String image = p.path("imageUrl").asText("");
            if (!image.isBlank() && image.length() <= 300) row.put("imageUrl", image);
        }
        return out;
    }

    private ObjectNode listCategories(Map<String, String> auth) {
        JsonNode body = call("Catalog", catalog + "/api/categories", auth);
        ObjectNode out = JSON.createObjectNode();
        ArrayNode rows = out.putArray("categories");
        for (JsonNode c : body.isArray() ? body : body.path("content")) {
            ObjectNode row = rows.addObject();
            copy(c, row, "id", "name", "slug", "productCount");
        }
        return out;
    }

    private ObjectNode listUsers(JsonNode args, Map<String, String> auth) {
        String url = identity + "/api/users?size=" + PAGE_SIZE + "&page=" + page(args)
                + opt("q", text(args, "q")) + opt("role", text(args, "role")) + opt("status", text(args, "status"));
        JsonNode body = call("Identity", url, auth);
        ObjectNode out = JSON.createObjectNode();
        out.put("totalElements", body.path("totalElements").asLong());
        ArrayNode rows = out.putArray("users");
        for (JsonNode u : body.path("content")) {
            ObjectNode row = rows.addObject();
            copy(u, row, "id", "email", "fullName", "phone", "status", "role", "createdAt");
        }
        return out;
    }

    private ObjectNode reviews(JsonNode args, Map<String, String> auth) {
        long id = args.path("productId").asLong(0);
        if (id <= 0) throw new IllegalArgumentException("Cần productId hợp lệ.");
        JsonNode body = call("Catalog", catalog + "/api/reviews/product/" + id + "?size=" + PAGE_SIZE, auth);
        ObjectNode out = JSON.createObjectNode();
        ArrayNode rows = out.putArray("reviews");
        for (JsonNode r : body.isArray() ? body : body.path("content")) {
            if (rows.size() >= PAGE_SIZE) break;
            ObjectNode row = rows.addObject();
            copy(r, row, "id", "userName", "rating", "createdAt");
            row.put("comment", cut(r.path("comment").asText(""), 300));
        }
        return out;
    }

    private ObjectNode searchKnowledge(JsonNode args) {
        String q = text(args, "q");
        if (q.isBlank()) throw new IllegalArgumentException("Cần nội dung tra cứu.");
        ObjectNode out = JSON.createObjectNode();
        ArrayNode rows = out.putArray("results");
        try {
            for (var hit : knowledge.search(q)) {
                if (rows.size() >= 3) break;
                rows.addObject().put("title", cut(hit.title(), 120)).put("text", cut(hit.text(), 700));
            }
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Chưa tra cứu được tài liệu lúc này.");
        }
        return out;
    }

    private ObjectNode knowledgeDocs(JsonNode args) {
        var page = knowledge.list(text(args, "q"), 0, PAGE_SIZE);
        ObjectNode out = JSON.createObjectNode();
        out.put("totalElements", page.getTotalElements());
        ArrayNode rows = out.putArray("documents");
        for (var d : page.getContent()) {
            ObjectNode row = rows.addObject();
            row.put("id", d.id()).put("title", cut(d.title(), 120)).put("filename", cut(d.filename(), 120))
                    .put("status", d.status()).put("chunkCount", d.chunkCount());
            if (d.errorMessage() != null) row.put("errorMessage", cut(d.errorMessage(), 200));
        }
        return out;
    }

    private JsonNode call(String provider, String url, Map<String, String> auth) {
        var result = http.call(provider, "GET", url, auth, null);
        if (result.status() == 404) throw new IllegalStateException("Không tìm thấy dữ liệu.");
        return result.body();
    }

    private static String date(String field, JsonNode args) {
        String value = text(args, field);
        if (value.isBlank()) return "";
        if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException("Ngày phải có dạng yyyy-MM-dd.");
        return field + "=" + value + "&";
    }
    private static int page(JsonNode args) { return (int) Math.max(0, Math.min(args.path("page").asLong(0), 1000)); }
    private static String text(JsonNode args, String field) {
        JsonNode value = args.path(field);
        return value.isTextual() ? cut(value.asText().strip(), 100) : "";
    }
    private static String opt(String key, String value) { return value.isBlank() ? "" : "&" + key + "=" + enc(value); }
    private static String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static String cut(String value, int max) { return value == null ? "" : value.length() <= max ? value : value.substring(0, max); }
    private static ObjectNode error(String message) { return JSON.createObjectNode().put("error", message); }
    private static void copy(JsonNode from, ObjectNode to, String... fields) {
        for (String field : fields) {
            JsonNode value = from.path(field);
            if (value.isMissingNode() || value.isNull()) continue;
            if (value.isTextual()) to.put(field, cut(value.asText(), 200)); else to.set(field, value);
        }
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> properties, List<String> required) {
        Map<String, Object> parameters = new java.util.LinkedHashMap<>();
        parameters.put("type", "OBJECT");
        if (!properties.isEmpty()) parameters.put("properties", properties);
        if (!required.isEmpty()) parameters.put("required", required);
        Map<String, Object> declaration = new java.util.LinkedHashMap<>();
        declaration.put("name", name);
        declaration.put("description", description);
        if (!properties.isEmpty()) declaration.put("parameters", parameters);
        return declaration;
    }
    private static Map<String, Object> props(Object... pairs) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
    private static Map<String, Object> str(String description) { return Map.of("type", "STRING", "description", description); }
    private static Map<String, Object> integer(String description) { return Map.of("type", "INTEGER", "description", description); }
}
