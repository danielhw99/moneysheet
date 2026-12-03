-- Existing records deliberately keep a NULL payment method.
CREATE TABLE payment_methods (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    name_key VARCHAR(100) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_payment_methods_name (user_id, name_key),
    CONSTRAINT fk_payment_methods_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

ALTER TABLE users ADD COLUMN payment_methods_initialized BOOLEAN NOT NULL DEFAULT FALSE;

-- Keep default rows and their initialization marker atomic.
START TRANSACTION;

INSERT INTO payment_methods (user_id, name, name_key, created_at, updated_at)
SELECT u.id, defaults.name, defaults.name, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM users u
CROSS JOIN (
    SELECT '신용카드' AS name UNION ALL SELECT '체크카드' UNION ALL SELECT '현금'
) defaults
WHERE u.payment_methods_initialized = FALSE;

UPDATE users SET payment_methods_initialized = TRUE WHERE payment_methods_initialized = FALSE;

COMMIT;

ALTER TABLE main_transactions
    ADD COLUMN payment_method_id BIGINT NULL,
    ADD KEY ix_transactions_payment_method (payment_method_id),
    ADD CONSTRAINT fk_transactions_payment_method FOREIGN KEY (payment_method_id)
        REFERENCES payment_methods(id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE money_memos
    ADD COLUMN payment_method_id BIGINT NULL,
    ADD KEY ix_memos_payment_method (payment_method_id),
    ADD CONSTRAINT fk_memos_payment_method FOREIGN KEY (payment_method_id)
        REFERENCES payment_methods(id) ON DELETE RESTRICT ON UPDATE RESTRICT;

ALTER TABLE fixed_payments
    ADD COLUMN payment_method_id BIGINT NULL,
    ADD KEY ix_payments_payment_method (payment_method_id),
    ADD CONSTRAINT fk_payments_payment_method FOREIGN KEY (payment_method_id)
        REFERENCES payment_methods(id) ON DELETE RESTRICT ON UPDATE RESTRICT;
