CREATE TABLE identity.accounts (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    workspace VARCHAR(16) NOT NULL CHECK (workspace IN ('TEACHER', 'STUDENT', 'PARENT')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_identity_accounts_email UNIQUE (email)
);

COMMENT ON TABLE identity.accounts IS 'Credential accounts; email is normalized to lowercase before storage';
