CREATE TABLE attempt.attempt_scores (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    score_version INT NOT NULL CHECK (score_version >= 1),
    ruleset TEXT NOT NULL CHECK (ruleset <> ''),
    status TEXT NOT NULL CHECK (status IN ('GRADED', 'PENDING_MANUAL_REVIEW')),
    auto_score NUMERIC(7,2) NOT NULL CHECK (auto_score >= 0),
    max_score NUMERIC(7,2) NOT NULL CHECK (max_score >= auto_score),
    scored_at TIMESTAMPTZ NOT NULL,
    graded_at TIMESTAMPTZ,
    CHECK ((status = 'GRADED') = (graded_at IS NOT NULL)),
    PRIMARY KEY (workspace_id, attempt_id, score_version),
    FOREIGN KEY (workspace_id, attempt_id)
        REFERENCES attempt.attempts(workspace_id, id) ON DELETE RESTRICT
);

CREATE INDEX attempt_scores_latest ON attempt.attempt_scores (workspace_id, attempt_id, score_version DESC);

CREATE TABLE attempt.attempt_item_results (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    score_version INT NOT NULL,
    question_id UUID NOT NULL,
    question_version INT NOT NULL CHECK (question_version >= 1),
    position INT NOT NULL CHECK (position BETWEEN 1 AND 200),
    question_type TEXT NOT NULL CHECK (question_type IN ('MULTIPLE_CHOICE', 'TRUE_FALSE', 'SHORT_ANSWER', 'ESSAY')),
    raw_answer JSONB,
    normalized_answer TEXT,
    outcome TEXT NOT NULL CHECK (outcome IN ('CORRECT', 'PARTIALLY_CORRECT', 'INCORRECT', 'UNANSWERED', 'PENDING_MANUAL_REVIEW')),
    score NUMERIC(5,2) CHECK (score >= 0),
    max_score NUMERIC(5,2) NOT NULL CHECK (max_score > 0 AND (score IS NULL OR score <= max_score)),
    CHECK ((outcome = 'PENDING_MANUAL_REVIEW') = (score IS NULL)),
    PRIMARY KEY (workspace_id, attempt_id, score_version, question_id),
    UNIQUE (workspace_id, attempt_id, score_version, position),
    FOREIGN KEY (workspace_id, attempt_id, score_version)
        REFERENCES attempt.attempt_scores(workspace_id, attempt_id, score_version) ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, attempt_id, question_id)
        REFERENCES attempt.attempt_items(workspace_id, attempt_id, question_id) ON DELETE RESTRICT
);

CREATE TABLE attempt.feedback_releases (
    workspace_id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    released_at TIMESTAMPTZ NOT NULL,
    released_by UUID NOT NULL,
    correlation_id TEXT NOT NULL,
    PRIMARY KEY (workspace_id, assignment_id)
);

CREATE TRIGGER immutable_attempt_score BEFORE UPDATE OR DELETE ON attempt.attempt_scores
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();

CREATE TRIGGER immutable_attempt_item_result BEFORE UPDATE OR DELETE ON attempt.attempt_item_results
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();

CREATE TRIGGER immutable_feedback_release BEFORE UPDATE OR DELETE ON attempt.feedback_releases
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();
