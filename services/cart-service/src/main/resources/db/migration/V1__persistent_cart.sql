CREATE TABLE cart_owners (
    user_id BIGINT PRIMARY KEY
);
CREATE TABLE cart_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    options VARCHAR(500) NOT NULL DEFAULT '',
    options_hash VARCHAR(64) NOT NULL,
    quantity INT NOT NULL,
    CONSTRAINT fk_cart_owner FOREIGN KEY (user_id) REFERENCES cart_owners(user_id),
    CONSTRAINT uk_cart_item UNIQUE (user_id, product_id, options_hash),
    CONSTRAINT ck_cart_quantity CHECK (quantity BETWEEN 1 AND 99)
);
CREATE TABLE cart_consumed_orders (
    order_id BIGINT PRIMARY KEY,
    user_id BIGINT NOT NULL
);
