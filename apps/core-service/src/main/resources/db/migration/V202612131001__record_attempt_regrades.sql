ALTER TABLE attempt.attempt_item_results
    ADD COLUMN key_version INT,
    ADD CONSTRAINT attempt_item_results_key_version_check CHECK (key_version > question_version);

CREATE INDEX attempt_assignment_lock ON attempt.attempts(workspace_id, assignment_id, id);

CREATE TABLE attempt.regrades (
    workspace_id UUID NOT NULL,
    id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    publication_id UUID NOT NULL,
    question_id UUID NOT NULL,
    from_version INT NOT NULL CHECK (from_version > 0),
    to_version INT NOT NULL CHECK (to_version > from_version),
    reason TEXT NOT NULL CHECK (char_length(reason) BETWEEN 1 AND 500 AND reason = btrim(reason)),
    actor_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    correlation_id TEXT NOT NULL,
    affected_count INT NOT NULL CHECK (affected_count >= 0),
    changed_count INT NOT NULL CHECK (changed_count BETWEEN 0 AND affected_count),
    PRIMARY KEY (workspace_id, id),
    UNIQUE (workspace_id, assignment_id, question_id, to_version)
);

CREATE TABLE attempt.regrade_changes (
    workspace_id UUID NOT NULL,
    regrade_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    student_id UUID NOT NULL,
    previous_score_version INT NOT NULL CHECK (previous_score_version > 0),
    score_version INT NOT NULL CHECK (score_version = previous_score_version + 1),
    old_score NUMERIC(7,2) NOT NULL CHECK (old_score >= 0),
    new_score NUMERIC(7,2) NOT NULL CHECK (new_score >= 0),
    old_status TEXT NOT NULL CHECK (old_status IN ('GRADED','PENDING_MANUAL_REVIEW')),
    new_status TEXT NOT NULL CHECK (new_status IN ('GRADED','PENDING_MANUAL_REVIEW')),
    PRIMARY KEY (workspace_id, regrade_id, attempt_id),
    FOREIGN KEY (workspace_id, regrade_id)
        REFERENCES attempt.regrades(workspace_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, attempt_id, previous_score_version)
        REFERENCES attempt.attempt_scores(workspace_id, attempt_id, score_version) ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, attempt_id, score_version)
        REFERENCES attempt.attempt_scores(workspace_id, attempt_id, score_version) ON DELETE RESTRICT
);

CREATE TABLE attempt.question_feedback (
    workspace_id UUID NOT NULL,
    id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    question_id UUID NOT NULL,
    student_id UUID NOT NULL,
    category TEXT NOT NULL CHECK (category IN ('WRONG_ANSWER_KEY','UNCLEAR_CONTENT','CONTENT_ERROR','OTHER')),
    comment VARCHAR(1000) NOT NULL CHECK (char_length(comment) > 0 AND comment = btrim(comment)),
    status TEXT NOT NULL CHECK (status IN ('OPEN','RESOLVED','DISMISSED')),
    created_at TIMESTAMPTZ NOT NULL,
    closed_at TIMESTAMPTZ,
    closed_by UUID,
    close_note VARCHAR(500),
    regrade_id UUID,
    CHECK (
        (status = 'OPEN' AND closed_at IS NULL AND closed_by IS NULL AND close_note IS NULL AND regrade_id IS NULL)
        OR (status = 'RESOLVED' AND closed_at IS NOT NULL AND closed_by IS NOT NULL AND close_note IS NULL AND regrade_id IS NOT NULL)
        OR (status = 'DISMISSED' AND closed_at IS NOT NULL AND closed_by IS NOT NULL AND regrade_id IS NULL)
    ),
    PRIMARY KEY (workspace_id, id),
    UNIQUE (workspace_id, attempt_id, question_id),
    FOREIGN KEY (workspace_id, attempt_id, question_id)
        REFERENCES attempt.attempt_items(workspace_id, attempt_id, question_id) ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, regrade_id)
        REFERENCES attempt.regrades(workspace_id, id) ON DELETE RESTRICT
);

CREATE TRIGGER immutable_regrades BEFORE UPDATE OR DELETE ON attempt.regrades
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();

CREATE TRIGGER immutable_regrade_changes BEFORE UPDATE OR DELETE ON attempt.regrade_changes
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();

CREATE FUNCTION attempt.guard_question_feedback() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF OLD.status = 'OPEN' AND NEW.status IN ('RESOLVED', 'DISMISSED')
            AND (to_jsonb(NEW) - ARRAY['status','closed_at','closed_by','close_note','regrade_id'])
                = (to_jsonb(OLD) - ARRAY['status','closed_at','closed_by','close_note','regrade_id']) THEN
            RETURN NEW;
        END IF;
    END IF;
    RAISE EXCEPTION 'Question feedback is immutable except when closed' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER immutable_question_feedback BEFORE UPDATE OR DELETE ON attempt.question_feedback
FOR EACH ROW EXECUTE FUNCTION attempt.guard_question_feedback();
