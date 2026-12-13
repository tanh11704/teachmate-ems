CREATE SCHEMA analytics;
COMMENT ON SCHEMA analytics IS 'Classroom-scoped learner evidence and Student Twin state history';

CREATE TABLE analytics.twin_evidence (
    workspace_id UUID NOT NULL,
    classroom_id UUID NOT NULL,
    student_id UUID NOT NULL,
    concept_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    score_version INT NOT NULL CHECK (score_version >= 1),
    assignment_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    publication_id UUID NOT NULL,
    concept_name TEXT NOT NULL,
    subject_name TEXT NOT NULL,
    source_type TEXT NOT NULL CHECK (source_type IN ('QUIZ', 'HOMEWORK', 'MOCK', 'DIAGNOSTIC', 'DRILL')),
    assignment_kind TEXT NOT NULL CHECK (assignment_kind IN ('STANDARD', 'SUPPLEMENTARY')),
    item_count INT NOT NULL CHECK (item_count > 0),
    answered_count INT NOT NULL CHECK (answered_count >= 0),
    unanswered_count INT NOT NULL CHECK (unanswered_count >= 0),
    pending_review_count INT NOT NULL CHECK (pending_review_count BETWEEN 0 AND item_count),
    earned_score NUMERIC(8,2) NOT NULL CHECK (earned_score >= 0),
    max_score NUMERIC(8,2) NOT NULL CHECK (max_score > 0 AND max_score >= earned_score),
    quality TEXT NOT NULL CHECK (quality IN ('VALID', 'PENDING_MANUAL_REVIEW')),
    observed_at TIMESTAMPTZ NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL,
    source_event_id UUID,
    policy_version TEXT NOT NULL CHECK (policy_version <> ''),
    CHECK (item_count = answered_count + unanswered_count),
    CHECK (quality <> 'VALID' OR pending_review_count = 0),
    PRIMARY KEY (workspace_id, attempt_id, score_version, concept_id),
    FOREIGN KEY (workspace_id, classroom_id)
        REFERENCES classroom.classrooms(workspace_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, attempt_id, score_version)
        REFERENCES attempt.attempt_scores(workspace_id, attempt_id, score_version) ON DELETE RESTRICT
);

CREATE INDEX twin_evidence_student_timeline
    ON analytics.twin_evidence (workspace_id, classroom_id, student_id, concept_id, observed_at);
CREATE INDEX twin_evidence_classroom_concepts
    ON analytics.twin_evidence (workspace_id, classroom_id, concept_id);
-- Supports the Attempt context's scoredAfter reconciliation port.
CREATE INDEX attempt_scores_twin_reconciliation
    ON attempt.attempt_scores (scored_at, attempt_id, score_version, workspace_id);

CREATE TABLE analytics.twin_concept_states (
    workspace_id UUID NOT NULL,
    classroom_id UUID NOT NULL,
    student_id UUID NOT NULL,
    concept_id UUID NOT NULL,
    revision BIGINT NOT NULL CHECK (revision >= 1),
    maturity TEXT NOT NULL CHECK (maturity IN ('NEW', 'INSUFFICIENT_DATA', 'EMERGING', 'ESTABLISHED')),
    policy_version TEXT NOT NULL CHECK (policy_version <> ''),
    attempt_count INT NOT NULL CHECK (attempt_count >= 0),
    valid_item_count INT NOT NULL CHECK (valid_item_count >= attempt_count),
    mastery_estimate NUMERIC(5,4) CHECK (mastery_estimate BETWEEN 0 AND 1),
    as_of TIMESTAMPTZ NOT NULL,
    computed_at TIMESTAMPTZ NOT NULL,
    trigger_attempt_id UUID NOT NULL,
    CHECK ((mastery_estimate IS NULL) = (maturity IN ('NEW', 'INSUFFICIENT_DATA'))),
    PRIMARY KEY (workspace_id, classroom_id, student_id, concept_id, revision),
    FOREIGN KEY (workspace_id, classroom_id)
        REFERENCES classroom.classrooms(workspace_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, trigger_attempt_id)
        REFERENCES attempt.attempts(workspace_id, id) ON DELETE RESTRICT
);

CREATE FUNCTION analytics.reject_twin_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Student Twin history is immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER immutable_twin_evidence BEFORE UPDATE OR DELETE ON analytics.twin_evidence
FOR EACH ROW EXECUTE FUNCTION analytics.reject_twin_mutation();

CREATE TRIGGER immutable_twin_concept_state BEFORE UPDATE OR DELETE ON analytics.twin_concept_states
FOR EACH ROW EXECUTE FUNCTION analytics.reject_twin_mutation();
