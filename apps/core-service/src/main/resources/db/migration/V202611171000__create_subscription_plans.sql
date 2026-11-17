CREATE SCHEMA subscription;

CREATE TABLE subscription.plans (
    id UUID PRIMARY KEY,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(120) NOT NULL,
    audience VARCHAR(16) NOT NULL CHECK (audience IN ('TEACHER', 'CENTER', 'ENTERPRISE')),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT plans_code_key UNIQUE (code),
    CONSTRAINT plans_code_check CHECK (code ~ '^[A-Z][A-Z0-9_]{2,39}$')
);
CREATE TABLE subscription.plan_versions (
    id UUID PRIMARY KEY,
    plan_id UUID NOT NULL REFERENCES subscription.plans(id) ON DELETE RESTRICT,
    version INT NOT NULL CHECK (version > 0),
    effective_from TIMESTAMPTZ NOT NULL,
    change_note VARCHAR(500) NOT NULL,
    created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT plan_versions_plan_id_version_key UNIQUE (plan_id, version),
    CONSTRAINT plan_versions_plan_id_effective_from_key UNIQUE (plan_id, effective_from)
);
CREATE TABLE subscription.plan_version_features (
    plan_version_id UUID NOT NULL REFERENCES subscription.plan_versions(id) ON DELETE RESTRICT,
    feature_code VARCHAR(40) NOT NULL,
    PRIMARY KEY (plan_version_id, feature_code)
);
CREATE TABLE subscription.plan_version_quotas (
    plan_version_id UUID NOT NULL REFERENCES subscription.plan_versions(id) ON DELETE RESTRICT,
    quota_code VARCHAR(40) NOT NULL,
    limit_value INT CHECK (limit_value >= 0),
    unlimited BOOLEAN NOT NULL,
    PRIMARY KEY (plan_version_id, quota_code),
    CONSTRAINT plan_version_quotas_limit_check CHECK (
        (unlimited AND limit_value IS NULL) OR (NOT unlimited AND limit_value IS NOT NULL)
    )
);
CREATE TABLE subscription.default_plans (
    subscriber_kind VARCHAR(16) PRIMARY KEY CHECK (subscriber_kind IN ('PERSONAL', 'ORGANIZATION')),
    plan_id UUID NOT NULL REFERENCES subscription.plans(id) ON DELETE RESTRICT,
    updated_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE subscription.plan_changes (
    id UUID PRIMARY KEY,
    actor_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    change_type VARCHAR(40) NOT NULL CHECK (change_type IN (
        'PLAN_CREATED', 'PLAN_VERSION_SCHEDULED', 'DEFAULT_PLAN_CHANGED'
    )),
    plan_id UUID NOT NULL REFERENCES subscription.plans(id) ON DELETE RESTRICT,
    previous_value JSONB,
    new_value JSONB NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX plan_changes_time_idx ON subscription.plan_changes (changed_at DESC, id DESC);
CREATE INDEX plan_changes_plan_idx ON subscription.plan_changes (plan_id, changed_at DESC);

CREATE FUNCTION subscription.reject_plan_version_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Gói và phiên bản đã lưu không cho phép thay đổi này' USING ERRCODE = 'P0001';
END;
$$;
CREATE TRIGGER plans_reject_delete BEFORE DELETE ON subscription.plans
    FOR EACH ROW EXECUTE FUNCTION subscription.reject_plan_version_mutation();
CREATE TRIGGER plans_protect_identity BEFORE UPDATE OF code, audience ON subscription.plans
    FOR EACH ROW WHEN (OLD.code IS DISTINCT FROM NEW.code OR OLD.audience IS DISTINCT FROM NEW.audience)
    EXECUTE FUNCTION subscription.reject_plan_version_mutation();
CREATE TRIGGER plan_versions_append_only BEFORE UPDATE OR DELETE ON subscription.plan_versions
    FOR EACH ROW EXECUTE FUNCTION subscription.reject_plan_version_mutation();
CREATE TRIGGER plan_version_features_append_only BEFORE UPDATE OR DELETE ON subscription.plan_version_features
    FOR EACH ROW EXECUTE FUNCTION subscription.reject_plan_version_mutation();
CREATE TRIGGER plan_version_quotas_append_only BEFORE UPDATE OR DELETE ON subscription.plan_version_quotas
    FOR EACH ROW EXECUTE FUNCTION subscription.reject_plan_version_mutation();
CREATE TRIGGER plan_changes_append_only BEFORE UPDATE OR DELETE ON subscription.plan_changes
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();

INSERT INTO subscription.plans (id, code, name, audience, created_at) VALUES
    ('00000000-0000-4000-8000-000000000105', 'TEACHER_FREE', 'Giáo viên miễn phí', 'TEACHER', '2026-11-01 00:00:00+07'),
    ('00000000-0000-4000-8000-000000000106', 'CENTER_STANDARD', 'Trung tâm tiêu chuẩn', 'CENTER', '2026-11-01 00:00:00+07');
INSERT INTO subscription.plan_versions (id, plan_id, version, effective_from, change_note, created_by, created_at)
SELECT CASE code WHEN 'TEACHER_FREE' THEN '00000000-0000-4000-8000-000000000107'::uuid
            ELSE '00000000-0000-4000-8000-000000000108'::uuid END,
       id, 1, '2026-11-01 00:00:00+07', 'Gói mặc định ban đầu (TM-105)',
       '00000000-0000-4000-8000-000000000002', '2026-11-01 00:00:00+07'
FROM subscription.plans;
INSERT INTO subscription.plan_version_features (plan_version_id, feature_code)
SELECT v.id, f.code FROM subscription.plan_versions v
CROSS JOIN (VALUES ('QUESTION_IMPORT'), ('ASSESSMENT_BLUEPRINT'), ('AI_CONCEPT_MAPPING')) AS f(code);
INSERT INTO subscription.plan_version_quotas (plan_version_id, quota_code, limit_value, unlimited)
SELECT v.id, q.code, CASE WHEN p.code = 'TEACHER_FREE' THEN q.limit_value ELSE NULL END,
       p.code = 'CENTER_STANDARD'
FROM subscription.plan_versions v JOIN subscription.plans p ON p.id = v.plan_id
CROSS JOIN (VALUES ('ACTIVE_STUDENTS', 500), ('CLASSROOMS', 50), ('TEACHER_SEATS', 1)) AS q(code, limit_value);
INSERT INTO subscription.default_plans (subscriber_kind, plan_id, updated_by, updated_at)
SELECT CASE code WHEN 'TEACHER_FREE' THEN 'PERSONAL' ELSE 'ORGANIZATION' END,
       id, '00000000-0000-4000-8000-000000000002', '2026-11-01 00:00:00+07'
FROM subscription.plans;
-- Seed is not a user operation; no plan_changes rows are created.
