CREATE SCHEMA consent;

CREATE TABLE consent.processing_policies (
    id UUID PRIMARY KEY,
    jurisdiction TEXT NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    status TEXT NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'RETIRED')),
    effective_from TIMESTAMPTZ NOT NULL,
    effective_to TIMESTAMPTZ,
    approval_reference VARCHAR(200),
    age_groups JSONB NOT NULL CHECK (jsonb_typeof(age_groups) = 'array'),
    purposes JSONB NOT NULL CHECK (jsonb_typeof(purposes) = 'array'),
    created_by UUID NOT NULL REFERENCES identity.accounts(id),
    published_by UUID REFERENCES identity.accounts(id),
    published_at TIMESTAMPTZ,
    UNIQUE (jurisdiction, version),
    CHECK (effective_to IS NULL OR effective_to > effective_from),
    CHECK (
        (status = 'DRAFT' AND approval_reference IS NULL AND published_by IS NULL AND published_at IS NULL)
        OR (status <> 'DRAFT' AND length(btrim(approval_reference)) > 0
            AND approval_reference IS NOT NULL AND published_by IS NOT NULL AND published_at IS NOT NULL)
    )
);
CREATE UNIQUE INDEX ux_processing_policies_published
    ON consent.processing_policies (jurisdiction) WHERE status = 'PUBLISHED';

CREATE TABLE consent.student_age_declarations (
    id UUID PRIMARY KEY,
    student_account_id UUID NOT NULL REFERENCES identity.accounts(id),
    policy_id UUID NOT NULL REFERENCES consent.processing_policies(id),
    age_group_code TEXT NOT NULL,
    declared_at TIMESTAMPTZ NOT NULL,
    declaration_order BIGINT GENERATED ALWAYS AS IDENTITY
);
CREATE INDEX ix_age_declarations_student_policy
    ON consent.student_age_declarations (student_account_id, policy_id, declaration_order DESC);

CREATE TABLE consent.student_jurisdictions (
    student_account_id UUID PRIMARY KEY REFERENCES identity.accounts(id),
    jurisdiction TEXT NOT NULL,
    verification_source TEXT NOT NULL,
    verified_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE consent.guardian_consents (
    id UUID PRIMARY KEY,
    grant_batch_id UUID NOT NULL,
    student_account_id UUID NOT NULL REFERENCES identity.accounts(id),
    guardian_account_id UUID NOT NULL REFERENCES identity.accounts(id),
    guardian_link_id UUID NOT NULL REFERENCES guardian.links(id),
    policy_id UUID NOT NULL REFERENCES consent.processing_policies(id),
    purpose TEXT NOT NULL CHECK (purpose IN (
        'CORE_ASSESSMENT', 'LEARNING_ANALYTICS', 'GUARDIAN_DISCLOSURE',
        'RESEARCH', 'MODEL_TRAINING', 'OPTIONAL_TELEMETRY'
    )),
    status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'WITHDRAWN', 'DISPUTED', 'EXPIRED')),
    granted_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ,
    withdrawn_at TIMESTAMPTZ,
    disputed_at TIMESTAMPTZ,
    guardian_email_verified_at TIMESTAMPTZ NOT NULL,
    relationship_assertion TEXT NOT NULL CHECK (length(btrim(relationship_assertion)) > 0),
    CHECK (student_account_id <> guardian_account_id),
    CHECK (expires_at IS NULL OR expires_at > granted_at),
    CHECK ((status = 'DISPUTED') = (disputed_at IS NOT NULL)),
    CHECK (status <> 'WITHDRAWN' OR withdrawn_at IS NOT NULL)
);
CREATE UNIQUE INDEX ux_guardian_consents_active
    ON consent.guardian_consents (student_account_id, guardian_account_id, purpose, policy_id)
    WHERE status = 'ACTIVE';
CREATE INDEX ix_guardian_consents_student_policy
    ON consent.guardian_consents (student_account_id, policy_id, purpose);
CREATE INDEX ix_guardian_consents_student_guardian
    ON consent.guardian_consents (student_account_id, guardian_account_id, granted_at DESC);

CREATE TABLE consent.consent_events (
    id UUID PRIMARY KEY,
    consent_id UUID NOT NULL REFERENCES consent.guardian_consents(id),
    actor_account_id UUID NOT NULL REFERENCES identity.accounts(id),
    action TEXT NOT NULL CHECK (action IN ('GRANTED', 'WITHDRAWN', 'DISPUTED')),
    reason VARCHAR(500),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_consent_events_consent ON consent.consent_events (consent_id, occurred_at);

CREATE TABLE consent.request_receipts (
    actor_account_id UUID NOT NULL REFERENCES identity.accounts(id),
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id),
    operation TEXT NOT NULL,
    request_key VARCHAR(255) NOT NULL,
    payload_hash VARCHAR(64) NOT NULL,
    response_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (actor_account_id, workspace_id, operation, request_key)
);

CREATE FUNCTION consent.reject_history_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Không cho phép sửa hoặc xóa lịch sử đồng ý' USING ERRCODE = 'P0001';
END;
$$;

CREATE TRIGGER age_declarations_append_only
    BEFORE UPDATE OR DELETE ON consent.student_age_declarations
    FOR EACH ROW EXECUTE FUNCTION consent.reject_history_change();
CREATE TRIGGER consent_events_append_only
    BEFORE UPDATE OR DELETE ON consent.consent_events
    FOR EACH ROW EXECUTE FUNCTION consent.reject_history_change();

INSERT INTO identity.permissions (code, name, description) VALUES
    ('CHILD_CONSENT_MANAGE', 'Quản lý đồng ý của người giám hộ', 'Xem và quản lý đồng ý xử lý dữ liệu của học sinh đã liên kết'),
    ('CONSENT_POLICY_MANAGE', 'Quản lý chính sách đồng ý', 'Soạn và công bố chính sách xử lý dữ liệu học sinh');
INSERT INTO identity.role_permissions (role, permission_code) VALUES
    ('PARENT', 'CHILD_CONSENT_MANAGE'),
    ('SYSTEM_ADMIN', 'CONSENT_POLICY_MANAGE');
