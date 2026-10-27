CREATE TABLE organization.membership_changes (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    membership_id UUID NOT NULL REFERENCES identity.memberships(id) ON DELETE CASCADE,
    target_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
    actor_account_id UUID NOT NULL REFERENCES identity.accounts(id),
    change_type VARCHAR(16) NOT NULL CHECK (change_type IN ('ROLE_CHANGED', 'SUSPENDED', 'REACTIVATED')),
    previous_role VARCHAR(32) NOT NULL REFERENCES identity.roles(code),
    new_role VARCHAR(32) NOT NULL REFERENCES identity.roles(code),
    previous_status VARCHAR(20) NOT NULL CHECK (previous_status IN ('INVITED', 'ACTIVE', 'SUSPENDED', 'LEFT')),
    new_status VARCHAR(20) NOT NULL CHECK (new_status IN ('INVITED', 'ACTIVE', 'SUSPENDED', 'LEFT')),
    reason VARCHAR(500) NOT NULL CHECK (length(btrim(reason)) > 0),
    changed_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_membership_changes_workspace_member_time
    ON organization.membership_changes (workspace_id, membership_id, changed_at DESC);
COMMENT ON TABLE organization.membership_changes IS 'Append-only membership audit: actor, reason and UTC time of each role/status change.';
