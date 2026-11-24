ALTER TABLE organization.workspaces
 ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
 ADD CONSTRAINT ck_workspaces_status CHECK (status IN ('ACTIVE','SUSPENDED')),
 ADD CONSTRAINT ck_workspaces_platform_active CHECK (type <> 'PLATFORM' OR status = 'ACTIVE'),
 ADD CONSTRAINT ck_workspaces_account_active CHECK (type NOT IN ('PLATFORM','ACCOUNT') OR status = 'ACTIVE');
COMMENT ON COLUMN organization.workspaces.status IS 'Administrative lock; PERSONAL and ORGANIZATION only';
CREATE TABLE identity.platform_admin_actions (
 id UUID PRIMARY KEY,
 actor_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 action_type VARCHAR(40) NOT NULL CHECK (action_type IN ('ACCOUNT_LOCKED','ACCOUNT_UNLOCKED','TENANT_LOCKED','TENANT_UNLOCKED')),
 target_account_id UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 target_workspace_id UUID REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
 previous_status VARCHAR(30) NOT NULL,
 new_status VARCHAR(30) NOT NULL,
 reason VARCHAR(500) NOT NULL CHECK (length(btrim(reason)) > 0),
 correlation_id VARCHAR(128),
 occurred_at TIMESTAMPTZ NOT NULL,
 CONSTRAINT ck_platform_admin_action_target CHECK (
  (action_type IN ('ACCOUNT_LOCKED','ACCOUNT_UNLOCKED') AND target_account_id IS NOT NULL AND target_workspace_id IS NULL)
  OR (action_type IN ('TENANT_LOCKED','TENANT_UNLOCKED') AND target_workspace_id IS NOT NULL AND target_account_id IS NULL)
 )
);
COMMENT ON TABLE identity.platform_admin_actions IS 'Append-only successful platform account and tenant lock changes; no read audit';
COMMENT ON COLUMN identity.platform_admin_actions.reason IS 'Required operator justification; restricted to platform administrators';
CREATE INDEX platform_admin_actions_time_idx ON identity.platform_admin_actions (occurred_at DESC, id DESC);
CREATE INDEX platform_admin_actions_account_idx ON identity.platform_admin_actions (target_account_id, occurred_at DESC);
CREATE INDEX platform_admin_actions_workspace_idx ON identity.platform_admin_actions (target_workspace_id, occurred_at DESC);
CREATE TRIGGER platform_admin_actions_append_only BEFORE UPDATE OR DELETE ON identity.platform_admin_actions
 FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();
