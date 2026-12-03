-- Deleting a payment method preserves records, amounts, and existing FK indexes.
ALTER TABLE main_transactions
    DROP FOREIGN KEY fk_transactions_payment_method,
    ADD CONSTRAINT fk_transactions_payment_method_set_null FOREIGN KEY (payment_method_id)
        REFERENCES payment_methods(id) ON DELETE SET NULL ON UPDATE RESTRICT;

ALTER TABLE money_memos
    DROP FOREIGN KEY fk_memos_payment_method,
    ADD CONSTRAINT fk_memos_payment_method_set_null FOREIGN KEY (payment_method_id)
        REFERENCES payment_methods(id) ON DELETE SET NULL ON UPDATE RESTRICT;

ALTER TABLE fixed_payments
    DROP FOREIGN KEY fk_payments_payment_method,
    ADD CONSTRAINT fk_payments_payment_method_set_null FOREIGN KEY (payment_method_id)
        REFERENCES payment_methods(id) ON DELETE SET NULL ON UPDATE RESTRICT;
