ALTER TABLE users
    ADD COLUMN google_picture_url VARCHAR(500) NULL,
    ADD COLUMN avatar_updated_at DATETIME(6) NULL;

CREATE TABLE user_avatars (
    user_id      BIGINT       NOT NULL PRIMARY KEY,
    content_type VARCHAR(40)  NOT NULL,
    data         MEDIUMBLOB   NOT NULL,
    CONSTRAINT fk_user_avatars_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
