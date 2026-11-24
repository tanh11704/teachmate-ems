CREATE SCHEMA feature_flag;
CREATE TABLE feature_flag.flags (
    id UUID PRIMARY KEY,
    key VARCHAR(64) NOT NULL UNIQUE CHECK (key ~ '^[A-Z][A-Z0-9_]{2,63}$'),
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500),
    revision INT NOT NULL CHECK (revision > 0),
    created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE feature_flag.flag_rules (
    id UUID PRIMARY KEY,
    flag_id UUID NOT NULL REFERENCES feature_flag.flags(id) ON DELETE RESTRICT,
    environment VARCHAR(16) NOT NULL CHECK (environment IN ('LOCAL','TEST','DEMO','PRODUCTION')),
    tenant_id UUID,
    enabled BOOLEAN NOT NULL,
    updated_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE NULLS NOT DISTINCT (flag_id, environment, tenant_id)
);
CREATE TABLE feature_flag.flag_changes (
    id UUID PRIMARY KEY,
    actor_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    change_type VARCHAR(32) NOT NULL CHECK (change_type IN ('FLAG_CREATED','RULE_SET','RULE_CLEARED')),
    flag_id UUID NOT NULL REFERENCES feature_flag.flags(id) ON DELETE RESTRICT,
    environment VARCHAR(16) CHECK (environment IN ('LOCAL','TEST','DEMO','PRODUCTION')),
    tenant_id UUID,
    previous_value JSONB,
    new_value JSONB NOT NULL,
    reason VARCHAR(500) NOT NULL CHECK (length(trim(reason)) > 0),
    changed_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX flag_changes_time_idx ON feature_flag.flag_changes (changed_at DESC, id DESC);
CREATE INDEX flag_changes_flag_idx ON feature_flag.flag_changes (flag_id, changed_at DESC);
CREATE TRIGGER flag_changes_append_only BEFORE UPDATE OR DELETE ON feature_flag.flag_changes
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();
CREATE FUNCTION feature_flag.reject_flag_delete() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Không cho phép xóa cờ tính năng' USING ERRCODE = 'P0001';
END;
$$;
CREATE TRIGGER flags_reject_delete BEFORE DELETE ON feature_flag.flags
    FOR EACH ROW EXECUTE FUNCTION feature_flag.reject_flag_delete();
