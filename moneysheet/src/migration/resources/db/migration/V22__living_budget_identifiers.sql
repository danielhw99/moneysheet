-- Rename identifiers only. Keep all rows, keys, amounts, modes, dates and nullability.
-- MySQL 8 atomic DDL: replace dependent checks in the same ALTER as the column renames.
ALTER TABLE monthly_budgets
    DROP CHECK ck_food_values,
    DROP CHECK ck_food_mode,
    DROP CHECK ck_food_complete,
    DROP CHECK ck_budget_ready,
    DROP CHECK ck_food_start_month,
    DROP CHECK ck_food_start_ready,
    RENAME COLUMN food_weekday TO living_budget_weekday,
    RENAME COLUMN food_saturday TO living_budget_saturday,
    RENAME COLUMN food_sunday TO living_budget_sunday,
    RENAME COLUMN food_payment_mode TO living_budget_payment_mode,
    RENAME COLUMN food_start_date TO living_budget_start_date,
    ADD CONSTRAINT ck_living_budget_values CHECK (
        (living_budget_weekday IS NULL OR living_budget_weekday BETWEEN 1 AND 9999999999) AND
        (living_budget_saturday IS NULL OR living_budget_saturday BETWEEN 1 AND 9999999999) AND
        (living_budget_sunday IS NULL OR living_budget_sunday BETWEEN 1 AND 9999999999)),
    ADD CONSTRAINT ck_living_budget_mode CHECK (living_budget_payment_mode IN ('THREE_INSTALLMENTS','MONTH_START')),
    ADD CONSTRAINT ck_living_budget_complete CHECK (
        (living_budget_weekday IS NULL AND living_budget_saturday IS NULL AND living_budget_sunday IS NULL) OR
        (living_budget_weekday IS NOT NULL AND living_budget_saturday IS NOT NULL AND living_budget_sunday IS NOT NULL)),
    ADD CONSTRAINT ck_budget_ready CHECK (setup_status <> 'READY' OR
        (living_budget_weekday IS NOT NULL AND living_budget_saturday IS NOT NULL AND living_budget_sunday IS NOT NULL)),
    ADD CONSTRAINT ck_living_budget_start_month CHECK (living_budget_start_date IS NULL OR
        (living_budget_start_date>=month_start AND YEAR(living_budget_start_date)=YEAR(month_start) AND MONTH(living_budget_start_date)=MONTH(month_start))),
    ADD CONSTRAINT ck_living_budget_start_ready CHECK (setup_status<>'READY' OR living_budget_start_date IS NOT NULL);
