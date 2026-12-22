CREATE TABLE password_reset_challenges (
 email_key VARCHAR(254) NOT NULL PRIMARY KEY,
 user_id BIGINT NULL,
 session_version BIGINT NULL,
 challenge_id VARCHAR(36), code_hash VARCHAR(255), proof_hash VARCHAR(64),
 expires_at DATETIME(6), sent_at DATETIME(6), window_started_at DATETIME(6),
 request_count INT NOT NULL DEFAULT 0, attempts INT NOT NULL DEFAULT 0,
 consumed BIT NOT NULL DEFAULT 0,
 KEY ix_password_reset_sent (sent_at)
);
-- No FK: unknown addresses share the same rate-limit row and response contract.
-- Recovery always rechecks the current account ID, verified email and session version under its lock.
