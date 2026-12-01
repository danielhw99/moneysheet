-- No backfill: existing accounts have not accepted the new terms or age assertion.
ALTER TABLE users
    ADD COLUMN terms_version VARCHAR(50) NULL,
    ADD COLUMN terms_agreed_at DATETIME(6) NULL,
    ADD COLUMN age_confirmed BOOLEAN NULL,
    ADD COLUMN age_confirmed_at DATETIME(6) NULL;
