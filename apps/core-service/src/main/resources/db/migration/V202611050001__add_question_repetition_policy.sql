ALTER TABLE assessment.policy_snapshots
    ADD COLUMN repetition_mode VARCHAR(32) NOT NULL DEFAULT 'ALLOW_REPEAT',
    ADD COLUMN repetition_unseen_percent INTEGER,
    ADD COLUMN min_reuse_interval_days INTEGER,
    ADD COLUMN max_exposures_per_student INTEGER,
    ADD CONSTRAINT repetition_mode_valid CHECK (repetition_mode IN ('UNSEEN_ONLY', 'PREVIOUSLY_INCORRECT', 'ALLOW_REPEAT', 'MIXED')),
    ADD CONSTRAINT repetition_percent_valid CHECK (
        (repetition_mode = 'MIXED' AND repetition_unseen_percent IS NOT NULL AND repetition_unseen_percent BETWEEN 1 AND 99)
        OR (repetition_mode <> 'MIXED' AND repetition_unseen_percent IS NULL)),
    ADD CONSTRAINT repetition_interval_valid CHECK (min_reuse_interval_days BETWEEN 0 AND 365),
    ADD CONSTRAINT repetition_limit_valid CHECK (max_exposures_per_student BETWEEN 1 AND 100),
    ADD CONSTRAINT unseen_only_no_reuse_limits CHECK (repetition_mode <> 'UNSEEN_ONLY'
        OR (min_reuse_interval_days IS NULL AND max_exposures_per_student IS NULL));
ALTER TABLE assessment.policy_snapshots ALTER COLUMN repetition_mode DROP DEFAULT;

CREATE TABLE assessment.question_exposures (
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
    student_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    question_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    exposed_at TIMESTAMPTZ NOT NULL,
    outcome VARCHAR(16) CHECK (outcome IN ('CORRECT', 'INCORRECT')),
    outcome_recorded_at TIMESTAMPTZ,
    CHECK ((outcome IS NULL) = (outcome_recorded_at IS NULL)),
    PRIMARY KEY (workspace_id, attempt_id, question_id)
);
COMMENT ON COLUMN assessment.question_exposures.question_id IS 'Canonical question identity supplied by questionbank public port; no cross-context questionbank FK. History spans classes and assessments within this workspace.';
COMMENT ON COLUMN assessment.question_exposures.exposed_at IS 'Server submission instant of a qualifying submitted attempt, not display/start/preview time.';
CREATE INDEX idx_question_exposures_student ON assessment.question_exposures
    (workspace_id, student_account_id, question_id, exposed_at DESC);

CREATE TABLE assessment.question_selection_decisions (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    policy_version INTEGER NOT NULL,
    student_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    requested_count INTEGER NOT NULL CHECK (requested_count > 0),
    shortfall INTEGER NOT NULL CHECK (shortfall >= 0 AND shortfall <= requested_count),
    target_unseen_count INTEGER NOT NULL CHECK (target_unseen_count >= 0 AND target_unseen_count <= requested_count),
    ratio_adjusted BOOLEAN NOT NULL,
    excluded_already_seen INTEGER NOT NULL CHECK (excluded_already_seen >= 0),
    excluded_not_previously_incorrect INTEGER NOT NULL CHECK (excluded_not_previously_incorrect >= 0),
    excluded_within_interval INTEGER NOT NULL CHECK (excluded_within_interval >= 0),
    excluded_limit_reached INTEGER NOT NULL CHECK (excluded_limit_reached >= 0),
    decided_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (workspace_id, assessment_id, policy_version)
        REFERENCES assessment.policy_snapshots(workspace_id, assessment_id, version) ON DELETE RESTRICT
);
CREATE INDEX idx_selection_decisions_student ON assessment.question_selection_decisions
    (workspace_id, assessment_id, student_account_id, decided_at);
CREATE TABLE assessment.question_selection_decision_items (
    decision_id UUID NOT NULL REFERENCES assessment.question_selection_decisions(id) ON DELETE RESTRICT,
    position INTEGER NOT NULL CHECK (position >= 0),
    question_id UUID NOT NULL,
    reason VARCHAR(32) NOT NULL CHECK (reason IN ('UNSEEN', 'PREVIOUSLY_INCORRECT', 'REPEAT_ALLOWED')),
    PRIMARY KEY (decision_id, position),
    UNIQUE (decision_id, question_id)
);
COMMENT ON COLUMN assessment.question_selection_decision_items.question_id IS 'Canonical questionbank identity, intentionally no cross-context FK.';
CREATE FUNCTION assessment.reject_selection_decision_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Selection decisions are immutable';
END;
$$;
CREATE TRIGGER selection_decisions_immutable BEFORE UPDATE OR DELETE ON assessment.question_selection_decisions
    FOR EACH ROW EXECUTE FUNCTION assessment.reject_selection_decision_mutation();
CREATE TRIGGER selection_decision_items_immutable BEFORE UPDATE OR DELETE ON assessment.question_selection_decision_items
    FOR EACH ROW EXECUTE FUNCTION assessment.reject_selection_decision_mutation();
