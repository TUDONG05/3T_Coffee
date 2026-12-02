ALTER TABLE payment_transactions ADD COLUMN provider VARCHAR(30) NOT NULL DEFAULT 'PAYOS';
ALTER TABLE payment_transactions ADD COLUMN payos_order_code BIGINT NULL;
ALTER TABLE payment_transactions ADD COLUMN payment_link_id VARCHAR(100) NULL;
ALTER TABLE payment_transactions ADD COLUMN qr_code VARCHAR(1000) NULL;
ALTER TABLE payment_transactions ADD COLUMN checkout_url VARCHAR(500) NULL;
ALTER TABLE payment_transactions ADD COLUMN expired_at TIMESTAMP NULL;
ALTER TABLE payment_transactions ADD COLUMN cancelled_at TIMESTAMP NULL;
ALTER TABLE payment_transactions ADD COLUMN cancellation_reason VARCHAR(255) NULL;
ALTER TABLE payment_transactions ADD COLUMN order_synced BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE payment_transactions ADD COLUMN reconciliation_note VARCHAR(500) NULL;

ALTER TABLE payment_transactions ADD CONSTRAINT uq_payment_payos_order_code UNIQUE (payos_order_code);
CREATE INDEX idx_payment_link_id ON payment_transactions (payment_link_id);
