CREATE TABLE demo_account_baseline (
    user_id BIGINT NOT NULL PRIMARY KEY,
    schema_version INT NOT NULL,
    payload JSON NOT NULL,
    captured_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_demo_baseline_owner FOREIGN KEY (user_id) REFERENCES demo_account(user_id) ON DELETE CASCADE,
    CONSTRAINT ck_demo_baseline_version CHECK (schema_version = 1)
) ENGINE=InnoDB;
