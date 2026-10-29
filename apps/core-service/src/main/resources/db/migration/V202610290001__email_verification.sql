ALTER TABLE identity.accounts ADD COLUMN email_verified_at TIMESTAMPTZ;
UPDATE identity.accounts SET email_verified_at = created_at WHERE google_subject IS NOT NULL;

CREATE TABLE identity.email_verifications (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    intent VARCHAR(16) CHECK (intent IN ('TEACHING', 'LEARNING', 'PARENTING')),
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_email_verifications_account_created ON identity.email_verifications (account_id, created_at);
COMMENT ON TABLE identity.email_verifications IS 'Single-use email verification attempts; only token hashes are persisted. NULL intent identifies existing-account verification without provisioning.';

CREATE TABLE identity.account_mail_dispatches (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    kind VARCHAR(32) NOT NULL CHECK (kind IN ('EMAIL_VERIFICATION', 'REGISTRATION_NOTICE')),
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_account_mail_dispatches_account_kind_created ON identity.account_mail_dispatches (account_id, kind, created_at);
COMMENT ON TABLE identity.account_mail_dispatches IS 'Account mail dispatch reservations for silent per-account throttling.';
