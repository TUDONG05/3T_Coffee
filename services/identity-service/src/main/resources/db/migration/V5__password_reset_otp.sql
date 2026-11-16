CREATE TABLE pending_password_resets (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    reset_id VARCHAR(36) NOT NULL UNIQUE,
    otp_hash VARCHAR(255) NOT NULL,
    reset_token_hash VARCHAR(255),
    expires_at TIMESTAMP NOT NULL,
    last_sent_at TIMESTAMP NOT NULL,
    window_started_at TIMESTAMP NOT NULL,
    send_count INT NOT NULL,
    failed_attempts INT NOT NULL,
    otp_verified_at TIMESTAMP NULL,
    consumed_at TIMESTAMP NULL
);
