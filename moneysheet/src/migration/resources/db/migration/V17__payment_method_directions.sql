-- Preserve every financial amount. Existing methods become expense methods.
ALTER TABLE payment_methods
    ADD COLUMN direction VARCHAR(20) NOT NULL DEFAULT 'EXPENSE',
    DROP INDEX uq_payment_methods_name,
    ADD UNIQUE KEY uq_payment_methods_name (user_id, direction, name_key),
    ADD CONSTRAINT ck_payment_methods_direction CHECK (direction IN ('EXPENSE','INCOME'));

ALTER TABLE monthly_cash_flows
    ADD COLUMN payment_method_id BIGINT NULL,
    ADD KEY ix_cash_flows_payment_method (payment_method_id),
    ADD CONSTRAINT fk_cash_flows_payment_method FOREIGN KEY (payment_method_id)
        REFERENCES payment_methods(id) ON DELETE SET NULL ON UPDATE RESTRICT;

START TRANSACTION;
UPDATE main_transactions SET payment_method_id = NULL WHERE direction = 'INCOME';
UPDATE money_memos SET payment_method_id = NULL WHERE direction = 'INCOME';
INSERT INTO payment_methods (user_id, name, name_key, direction, created_at, updated_at)
SELECT u.id, defaults.name, defaults.name, 'INCOME', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM users u CROSS JOIN (
    SELECT '체크카드' AS name UNION ALL SELECT '계좌이체' UNION ALL SELECT '현금'
) defaults;
COMMIT;
