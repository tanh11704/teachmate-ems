CREATE TABLE subscription.active_student_snapshots (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
    cycle_month DATE NOT NULL CHECK (EXTRACT(DAY FROM cycle_month) = 1),
    revision INT NOT NULL CHECK (revision >= 1),
    rule_version SMALLINT NOT NULL CHECK (rule_version >= 1),
    student_count INT NOT NULL CHECK (student_count >= 0),
    computed_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(500),
    created_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT active_student_snapshots_actor_check CHECK ((created_by IS NULL) = (reason IS NULL)),
    CONSTRAINT active_student_snapshots_revision_actor_check CHECK (revision = 1 OR created_by IS NOT NULL),
    CONSTRAINT active_student_snapshots_unique UNIQUE (workspace_id, cycle_month, revision)
);

CREATE TABLE subscription.active_student_snapshot_members (
    snapshot_id UUID NOT NULL REFERENCES subscription.active_student_snapshots(id) ON DELETE RESTRICT,
    student_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    PRIMARY KEY (snapshot_id, student_id)
);

CREATE TRIGGER active_student_snapshots_append_only
    BEFORE UPDATE OR DELETE ON subscription.active_student_snapshots
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();

CREATE TRIGGER active_student_snapshot_members_append_only
    BEFORE UPDATE OR DELETE ON subscription.active_student_snapshot_members
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();

COMMENT ON TABLE subscription.active_student_snapshots IS
    'Append-only audit trail. Revisions start at 1 per workspace and month; the highest revision is current. rule_version records the counting rule used.';
COMMENT ON TABLE subscription.active_student_snapshot_members IS
    'Immutable student membership for each snapshot revision in the audit trail.';
