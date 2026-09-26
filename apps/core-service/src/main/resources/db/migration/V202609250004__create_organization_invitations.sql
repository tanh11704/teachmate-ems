CREATE TABLE organization.invitations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    email VARCHAR(254) NOT NULL,
    role VARCHAR(32) NOT NULL REFERENCES identity.roles(code),
    invited_by UUID NOT NULL REFERENCES identity.accounts(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    code_hash VARCHAR(64) NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    accepted_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ
);

CREATE INDEX idx_invitations_workspace_created
    ON organization.invitations(workspace_id, created_at DESC);

CREATE INDEX idx_invitations_pending_email
    ON organization.invitations(workspace_id, email, role)
    WHERE status = 'PENDING';

COMMENT ON TABLE organization.invitations IS
    'Single-use, email-bound invitations; only SHA-256 hashes of link tokens and codes are stored';
