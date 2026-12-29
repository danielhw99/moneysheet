-- No automatic delegation or account selection.
ALTER TABLE admin_memberships
    ADD COLUMN demo_management BIT NOT NULL DEFAULT b'0';

CREATE TABLE demo_account (
    user_id BIGINT NOT NULL PRIMARY KEY,
    slot TINYINT NOT NULL DEFAULT 1,
    changes_allowed BIT NOT NULL DEFAULT b'0',
    revision BIGINT NOT NULL DEFAULT 1,
    UNIQUE KEY uq_demo_slot (slot),
    CONSTRAINT ck_demo_slot CHECK (slot = 1),
    CONSTRAINT ck_demo_revision CHECK (revision > 0),
    CONSTRAINT fk_demo_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB;
