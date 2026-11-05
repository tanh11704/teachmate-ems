CREATE TABLE platform.media_assets (
    id UUID PRIMARY KEY,
    owner_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    workspace_id UUID REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    purpose VARCHAR(40) NOT NULL,
    object_key VARCHAR(512) NOT NULL UNIQUE,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMPTZ,
    CONSTRAINT ck_media_purpose CHECK (
        purpose IN ('ACCOUNT_AVATAR', 'ORGANIZATION_LOGO')
    )
);

CREATE INDEX ix_media_assets_owner ON platform.media_assets (owner_account_id);
CREATE INDEX ix_media_assets_workspace ON platform.media_assets (workspace_id)
    WHERE workspace_id IS NOT NULL;

ALTER TABLE identity.accounts
    ADD COLUMN avatar_media_id UUID REFERENCES platform.media_assets(id) ON DELETE SET NULL;

ALTER TABLE organization.workspaces
    ADD COLUMN logo_media_id UUID REFERENCES platform.media_assets(id) ON DELETE SET NULL;

COMMENT ON TABLE platform.media_assets IS
    'Metadata and ownership for reusable profile media stored outside PostgreSQL';
