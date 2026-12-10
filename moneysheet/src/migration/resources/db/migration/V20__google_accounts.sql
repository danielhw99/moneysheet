ALTER TABLE users MODIFY COLUMN password_hash VARCHAR(255) NULL;
CREATE TABLE google_accounts (
 id BIGINT NOT NULL AUTO_INCREMENT,
 user_id BIGINT NOT NULL,
 subject VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 email VARCHAR(254) NOT NULL,
 created_at DATETIME(6) NOT NULL,
 updated_at DATETIME(6) NOT NULL,
 PRIMARY KEY (id),
 CONSTRAINT uk_google_accounts_subject UNIQUE (subject),
 CONSTRAINT uk_google_accounts_user UNIQUE (user_id),
 CONSTRAINT fk_google_accounts_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
