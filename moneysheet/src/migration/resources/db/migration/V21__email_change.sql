CREATE TABLE email_change_verifications (
 user_id BIGINT NOT NULL PRIMARY KEY,
 new_email_key VARCHAR(254) NOT NULL,
 previous_email_key VARCHAR(254) NOT NULL,
 session_version BIGINT NOT NULL,
 challenge_id VARCHAR(36), code_hash VARCHAR(255), proof_hash VARCHAR(64),
 expires_at DATETIME(6), proof_expires_at DATETIME(6), sent_at DATETIME(6), window_started_at DATETIME(6),
 request_count INT NOT NULL DEFAULT 0, attempts INT NOT NULL DEFAULT 0, consumed BIT NOT NULL DEFAULT 0,
 KEY ix_email_change_sent (sent_at),
 CONSTRAINT fk_email_change_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE TABLE email_change_notifications (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 recipient VARCHAR(254) NOT NULL,
 created_at DATETIME(6) NOT NULL, next_attempt_at DATETIME(6) NOT NULL, attempts INT NOT NULL DEFAULT 0,
 KEY ix_email_change_notification_due (next_attempt_at),
 KEY ix_email_change_notification_created (created_at),
 CONSTRAINT fk_email_notification_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
