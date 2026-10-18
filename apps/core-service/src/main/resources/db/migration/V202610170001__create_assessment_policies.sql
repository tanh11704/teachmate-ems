CREATE TABLE assessment.assessments (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
    title VARCHAR(160) NOT NULL CHECK (length(trim(title)) > 0),
    current_version INTEGER NOT NULL CHECK (current_version > 0),
    UNIQUE (workspace_id, id)
);
CREATE INDEX idx_assessments_workspace_title ON assessment.assessments(workspace_id, title, id);

CREATE TABLE assessment.policy_snapshots (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    duration_seconds INTEGER NOT NULL CHECK (duration_seconds BETWEEN 1 AND 604800),
    max_attempts INTEGER NOT NULL CHECK (max_attempts BETWEEN 1 AND 100),
    feedback_release_mode VARCHAR(32) NOT NULL CHECK (feedback_release_mode IN ('AFTER_WINDOW_CLOSE', 'AFTER_FINAL_SUBMISSION', 'MANUAL_RELEASE')),
    feedback_detail_level VARCHAR(32) NOT NULL CHECK (feedback_detail_level IN ('SCORE_ONLY', 'SCORE_AND_CORRECTNESS', 'FULL_EXPLANATION')),
    shuffle_questions BOOLEAN NOT NULL,
    shuffle_answers BOOLEAN NOT NULL,
    opens_at TIMESTAMPTZ NOT NULL,
    closes_at TIMESTAMPTZ NOT NULL CHECK (closes_at > opens_at),
    reconnect_grace_seconds INTEGER NOT NULL CHECK (reconnect_grace_seconds BETWEEN 0 AND 604800),
    created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (workspace_id, assessment_id, version),
    FOREIGN KEY (workspace_id, assessment_id) REFERENCES assessment.assessments(workspace_id, id) ON DELETE RESTRICT
);
ALTER TABLE assessment.assessments ADD CONSTRAINT assessments_current_policy_fk
    FOREIGN KEY (workspace_id, id, current_version)
    REFERENCES assessment.policy_snapshots(workspace_id, assessment_id, version)
    DEFERRABLE INITIALLY DEFERRED;

CREATE FUNCTION assessment.reject_policy_snapshot_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Policy snapshots are immutable';
END;
$$;
CREATE TRIGGER policy_snapshots_immutable BEFORE UPDATE OR DELETE ON assessment.policy_snapshots
    FOR EACH ROW EXECUTE FUNCTION assessment.reject_policy_snapshot_mutation();
