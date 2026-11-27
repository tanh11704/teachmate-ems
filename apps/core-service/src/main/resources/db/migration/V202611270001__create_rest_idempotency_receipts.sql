-- Receipts belong to the platform REST boundary, not to a business aggregate.
CREATE TABLE platform.create_receipts (
    tenant_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    actor_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    operation VARCHAR(255) NOT NULL,
    key_hash CHAR(64) NOT NULL,
    body_hash CHAR(64) NOT NULL,
    response TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, actor_id, operation, key_hash)
);
CREATE INDEX create_receipts_expiry_idx ON platform.create_receipts(expires_at);
