ALTER TABLE users ADD COLUMN google_sub VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NULL;
CREATE UNIQUE INDEX uk_users_google_sub ON users (google_sub);

CREATE TABLE google_login_challenges (
    nonce_hash VARCHAR(64) NOT NULL PRIMARY KEY,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP NULL
);
CREATE INDEX idx_google_challenge_expiry ON google_login_challenges (expires_at);
