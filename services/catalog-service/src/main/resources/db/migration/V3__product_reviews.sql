-- V3: Create reviews table for product reviews and ratings
CREATE TABLE reviews (
    id           BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    product_id   BIGINT NOT NULL,
    user_id      BIGINT NOT NULL,
    user_name    VARCHAR(150) NOT NULL,
    rating       INT NOT NULL COMMENT '1 to 5 stars',
    comment      TEXT,
    created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_review_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE,
    CONSTRAINT chk_review_rating CHECK (rating >= 1 AND rating <= 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_review_product ON reviews (product_id);
CREATE INDEX idx_review_user ON reviews (user_id);
