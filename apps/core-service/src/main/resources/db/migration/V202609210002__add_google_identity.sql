ALTER TABLE identity.accounts ALTER COLUMN password_hash DROP NOT NULL;
ALTER TABLE identity.accounts ADD COLUMN google_subject VARCHAR(255);
ALTER TABLE identity.accounts ADD CONSTRAINT uq_identity_accounts_google_subject UNIQUE (google_subject);
