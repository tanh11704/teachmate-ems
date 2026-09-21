CREATE TABLE identity.authorization_codes (
    id UUID PRIMARY KEY,
    code_hash VARCHAR(64) NOT NULL UNIQUE,
    account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    portal VARCHAR(16) NOT NULL CHECK (portal IN ('EDUCATOR', 'STUDENT', 'PARENT', 'ADMIN')),
    redirect_uri VARCHAR(512) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_identity_authorization_codes_expiry
    ON identity.authorization_codes(expires_at);

COMMENT ON TABLE identity.authorization_codes IS
    'Hashed, single-use portal handoff codes; raw codes are never persisted';
