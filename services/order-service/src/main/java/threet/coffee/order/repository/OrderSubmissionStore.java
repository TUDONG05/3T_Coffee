package threet.coffee.order.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import threet.coffee.order.exception.OrderExceptions.OrderConflictException;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class OrderSubmissionStore {
    private record Submission(String hash, Long orderId) {}
    private final JdbcTemplate jdbc;
    public OrderSubmissionStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Long claim(long user, String key, String hash) {
        // The unique request row serializes concurrent retries across service replicas.
        jdbc.update("INSERT INTO order_submissions (user_id, request_key, request_hash) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE user_id = user_id", user, key, hash);
        var existing = jdbc.queryForObject("SELECT request_hash, order_id FROM order_submissions WHERE user_id = ? AND request_key = ? FOR UPDATE",
                (row, index) -> new Submission(row.getString("request_hash"), row.getObject("order_id", Long.class)), user, key);
        if (existing == null) throw new IllegalStateException("Missing submission");
        if (!existing.hash.equals(hash)) throw new OrderConflictException("Mã gửi đơn đã được dùng cho nội dung khác. Vui lòng kiểm tra lịch sử đơn hàng.");
        return existing.orderId;
    }

    public void complete(long user, String key, long orderId) {
        jdbc.update("UPDATE order_submissions SET order_id = ? WHERE user_id = ? AND request_key = ?", orderId, user, key);
    }
}
