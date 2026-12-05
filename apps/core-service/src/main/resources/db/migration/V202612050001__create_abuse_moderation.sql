CREATE SCHEMA moderation;

-- Guard appeal reversal against a later, unrelated lock on the same account.
ALTER TABLE identity.accounts ADD COLUMN current_lock_action_id UUID;

CREATE TABLE moderation.cases (
    id UUID PRIMARY KEY,
    target_type VARCHAR(32) NOT NULL CHECK (target_type IN ('ACCOUNT')),
    target_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED')),
    report_count INTEGER NOT NULL CHECK (report_count >= 0),
    opened_at TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    version INTEGER NOT NULL CHECK (version >= 0),
    CHECK ((status = 'OPEN') = (resolved_at IS NULL))
);

CREATE UNIQUE INDEX moderation_open_case_target ON moderation.cases (target_type, target_id)
    WHERE status = 'OPEN';
CREATE INDEX moderation_case_queue ON moderation.cases (opened_at DESC, id DESC);
CREATE INDEX moderation_case_status_queue ON moderation.cases (status, opened_at DESC, id DESC);
CREATE INDEX moderation_case_target ON moderation.cases (target_id);

CREATE TABLE moderation.reports (
    id UUID PRIMARY KEY,
    case_id UUID NOT NULL REFERENCES moderation.cases(id) ON DELETE RESTRICT,
    reporter_id UUID NOT NULL,
    category VARCHAR(32) NOT NULL CHECK (
        category IN ('HARASSMENT', 'SPAM', 'INAPPROPRIATE_CONTENT', 'IMPERSONATION', 'OTHER')
    ),
    description VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (case_id, reporter_id)
);
CREATE INDEX moderation_report_reporter_time ON moderation.reports (reporter_id, created_at DESC);

CREATE TABLE moderation.decisions (
    id UUID PRIMARY KEY,
    case_id UUID NOT NULL REFERENCES moderation.cases(id) ON DELETE RESTRICT,
    moderator_id UUID NOT NULL,
    action VARCHAR(16) NOT NULL CHECK (action IN ('WARN', 'HIDE_AVATAR', 'LOCK', 'DISMISS', 'REVERSE')),
    reason VARCHAR(500) NOT NULL CHECK (length(btrim(reason)) > 0),
    appeal_id UUID,
    lock_action_id UUID,
    correlation_id VARCHAR(128) NOT NULL,
    decided_at TIMESTAMPTZ NOT NULL,
    CHECK ((action = 'REVERSE') = (appeal_id IS NOT NULL)),
    CHECK ((action = 'LOCK') = (lock_action_id IS NOT NULL)),
    UNIQUE (appeal_id)
);
CREATE UNIQUE INDEX moderation_case_original_decision ON moderation.decisions (case_id)
    WHERE action <> 'REVERSE';
CREATE INDEX moderation_decision_case_time ON moderation.decisions (case_id, decided_at, id);
CREATE TRIGGER moderation_decisions_append_only
    BEFORE UPDATE OR DELETE ON moderation.decisions
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();

CREATE TABLE moderation.appeals (
    id UUID PRIMARY KEY,
    decision_id UUID NOT NULL UNIQUE REFERENCES moderation.decisions(id) ON DELETE RESTRICT,
    appellant_id UUID NOT NULL,
    statement VARCHAR(1000) NOT NULL CHECK (length(btrim(statement)) > 0),
    status VARCHAR(16) NOT NULL CHECK (status IN ('OPEN', 'UPHELD', 'OVERTURNED')),
    resolver_id UUID,
    resolution_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    CHECK (
        (status = 'OPEN' AND resolver_id IS NULL AND resolution_reason IS NULL AND resolved_at IS NULL)
        OR (status <> 'OPEN' AND resolver_id IS NOT NULL AND resolution_reason IS NOT NULL AND resolved_at IS NOT NULL)
    )
);
CREATE INDEX moderation_appeal_queue ON moderation.appeals (created_at DESC, id DESC);
CREATE INDEX moderation_appeal_status_queue ON moderation.appeals (status, created_at DESC, id DESC);
ALTER TABLE moderation.decisions ADD CONSTRAINT moderation_reversal_appeal_fk
    FOREIGN KEY (appeal_id) REFERENCES moderation.appeals(id) ON DELETE RESTRICT;

INSERT INTO identity.permissions (code, name, description) VALUES
    ('MODERATION_MANAGE', 'Kiểm duyệt nội dung', 'Xử lý báo cáo lạm dụng và khiếu nại');
INSERT INTO identity.role_permissions (role, permission_code) VALUES
    ('SYSTEM_ADMIN', 'MODERATION_MANAGE');

ALTER TABLE platform.audit_trail DROP CONSTRAINT audit_trail_source_check;
ALTER TABLE platform.audit_trail ADD CONSTRAINT audit_trail_source_check CHECK (
    source IN ('PLATFORM_ADMIN', 'ACCESS_CONTROL', 'MEMBERSHIP', 'PLAN', 'SUBSCRIPTION',
               'ACTIVE_STUDENT', 'FEATURE_FLAG', 'MODERATION')
);
