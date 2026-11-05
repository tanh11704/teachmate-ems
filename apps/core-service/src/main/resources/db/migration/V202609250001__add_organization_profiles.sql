ALTER TABLE organization.workspaces
    ADD COLUMN slug VARCHAR(80),
    ADD COLUMN description VARCHAR(1000),
    ADD COLUMN contact_email VARCHAR(254),
    ADD COLUMN phone VARCHAR(32),
    ADD COLUMN website VARCHAR(512),
    ADD COLUMN address VARCHAR(500),
    ADD COLUMN updated_at TIMESTAMPTZ;

UPDATE organization.workspaces
SET slug = 'workspace-' || replace(id::text, '-', ''),
    updated_at = created_at;

ALTER TABLE organization.workspaces
    ALTER COLUMN slug SET NOT NULL,
    ALTER COLUMN slug SET DEFAULT ('workspace-' || replace(gen_random_uuid()::text, '-', '')),
    ALTER COLUMN updated_at SET NOT NULL,
    ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

CREATE UNIQUE INDEX uk_organization_workspaces_slug
    ON organization.workspaces (slug);

COMMENT ON COLUMN organization.workspaces.slug IS
    'Stable, human-readable workspace identifier used by organization management URLs';
