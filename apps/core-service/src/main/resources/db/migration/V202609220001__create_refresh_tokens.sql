CREATE TABLE identity.refresh_tokens (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL,
    account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    replaced_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_refresh_token_replacement
        FOREIGN KEY (replaced_by) REFERENCES identity.refresh_tokens(id)
        DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX idx_refresh_tokens_account ON identity.refresh_tokens(account_id);
CREATE INDEX idx_refresh_tokens_family ON identity.refresh_tokens(family_id);
CREATE INDEX idx_refresh_tokens_expiry ON identity.refresh_tokens(expires_at);

COMMENT ON TABLE identity.refresh_tokens IS
    'Hashed opaque refresh tokens with rotation, family revocation and reuse detection';
