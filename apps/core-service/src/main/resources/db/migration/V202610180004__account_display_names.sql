ALTER TABLE identity.accounts ADD COLUMN display_name VARCHAR(100);
ALTER TABLE identity.accounts ADD CONSTRAINT ck_account_display_name
    CHECK (display_name IS NULL OR length(trim(display_name)) BETWEEN 1 AND 100);
