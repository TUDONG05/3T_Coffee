-- V4: one review per product per purchase (order), editable for a limited time
ALTER TABLE reviews
    ADD COLUMN order_id   BIGINT NULL AFTER user_id,
    ADD COLUMN updated_at DATETIME(6) NULL;

CREATE UNIQUE INDEX uq_review_user_product_order ON reviews (user_id, product_id, order_id);
