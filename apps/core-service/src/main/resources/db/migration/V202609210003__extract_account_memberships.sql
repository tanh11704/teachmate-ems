ALTER TABLE identity.accounts ALTER COLUMN password_hash TYPE VARCHAR(255);
ALTER TABLE identity.accounts ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE identity.accounts ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE identity.accounts ADD COLUMN personal_workspace_id UUID;

UPDATE identity.accounts SET personal_workspace_id = gen_random_uuid();
ALTER TABLE identity.accounts ALTER COLUMN personal_workspace_id SET NOT NULL;

CREATE TABLE organization.workspaces (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    type VARCHAR(20) NOT NULL CHECK (type IN ('PERSONAL', 'ORGANIZATION')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO organization.workspaces (id, name, type, created_at)
SELECT personal_workspace_id, 'Không gian cá nhân', 'PERSONAL', created_at
FROM identity.accounts;

CREATE TABLE identity.memberships (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL CHECK (
        role IN ('TEACHER', 'STUDENT', 'PARENT', 'ORG_MANAGER', 'REVIEWER', 'SYSTEM_ADMIN')
    ),
    status VARCHAR(20) NOT NULL CHECK (status IN ('INVITED', 'ACTIVE', 'SUSPENDED', 'LEFT')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_membership_account_workspace_role UNIQUE (account_id, workspace_id, role)
);

INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at)
SELECT gen_random_uuid(), id, personal_workspace_id, workspace, 'ACTIVE', created_at
FROM identity.accounts;

ALTER TABLE identity.accounts DROP COLUMN workspace;
ALTER TABLE identity.accounts DROP COLUMN personal_workspace_id;

CREATE INDEX idx_identity_memberships_account_status
    ON identity.memberships(account_id, status);
CREATE INDEX idx_identity_memberships_workspace
    ON identity.memberships(workspace_id);

COMMENT ON TABLE organization.workspaces IS
    'Organization-owned personal and organizational workspaces';
COMMENT ON TABLE identity.memberships IS
    'Account roles scoped to a workspace; portal access is derived from active roles';
