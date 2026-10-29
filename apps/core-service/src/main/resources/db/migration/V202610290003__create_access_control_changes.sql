CREATE TABLE identity.access_control_changes (
    id UUID PRIMARY KEY,
    actor_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    change_type VARCHAR(40) NOT NULL CHECK (change_type IN ('ROLE_CREATED', 'ROLE_UPDATED', 'ROLE_PERMISSIONS_REPLACED', 'ACCOUNT_OVERRIDES_REPLACED')),
    role_code VARCHAR(32) REFERENCES identity.roles(code) ON DELETE RESTRICT,
    target_account_id UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    workspace_id UUID REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
    previous_value JSONB,
    new_value JSONB NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT access_control_change_target CHECK (
        (change_type IN ('ROLE_CREATED', 'ROLE_UPDATED', 'ROLE_PERMISSIONS_REPLACED') AND role_code IS NOT NULL AND target_account_id IS NULL AND workspace_id IS NULL)
        OR (change_type = 'ACCOUNT_OVERRIDES_REPLACED' AND role_code IS NULL AND target_account_id IS NOT NULL AND workspace_id IS NOT NULL)
    )
);
COMMENT ON TABLE identity.access_control_changes IS 'Append-only audit of successful identity RBAC changes';
CREATE INDEX access_control_changes_time_idx ON identity.access_control_changes (changed_at DESC, id DESC);
CREATE INDEX access_control_changes_account_idx ON identity.access_control_changes (target_account_id, workspace_id, changed_at DESC);
CREATE INDEX access_control_changes_role_idx ON identity.access_control_changes (role_code, changed_at DESC);
CREATE FUNCTION identity.reject_audit_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Audit records are append-only' USING ERRCODE = 'P0001';
END;
$$;
CREATE TRIGGER access_control_changes_append_only BEFORE UPDATE OR DELETE ON identity.access_control_changes
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();
-- TM-34 retains membership lifecycle ON DELETE CASCADE; only updates are rejected here.
CREATE TRIGGER membership_changes_reject_update BEFORE UPDATE ON organization.membership_changes
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();
