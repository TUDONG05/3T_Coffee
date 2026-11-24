ALTER TABLE order_items MODIFY COLUMN product_name VARCHAR(200) NOT NULL;
ALTER TABLE order_items MODIFY COLUMN options VARCHAR(500);

CREATE TABLE order_submissions (
    user_id BIGINT NOT NULL,
    request_key VARCHAR(36) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    order_id BIGINT,
    PRIMARY KEY (user_id, request_key),
    CONSTRAINT fk_submission_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE
);
