CREATE TABLE attempt.attempts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    publication_id UUID NOT NULL,
    policy_version INT NOT NULL CHECK (policy_version > 0),
    items_version INT NOT NULL CHECK (items_version > 0),
    student_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    attempt_number INT NOT NULL CHECK (attempt_number > 0),
    max_attempts INT NOT NULL CHECK (max_attempts BETWEEN 1 AND 100),
    status VARCHAR(16) NOT NULL CHECK (status IN ('IN_PROGRESS', 'EXPIRED')),
    started_at TIMESTAMPTZ NOT NULL,
    deadline TIMESTAMPTZ NOT NULL,
    window_opens_at TIMESTAMPTZ NOT NULL,
    window_closes_at TIMESTAMPTZ NOT NULL,
    duration_seconds INT NOT NULL CHECK (duration_seconds BETWEEN 0 AND 604800),
    shuffle_questions BOOLEAN NOT NULL,
    shuffle_answers BOOLEAN NOT NULL,
    CHECK (attempt_number <= max_attempts),
    CHECK (started_at < deadline AND deadline <= window_closes_at),
    CHECK (window_opens_at <= started_at AND started_at < window_closes_at),
    UNIQUE (workspace_id, id),
    CONSTRAINT attempt_number_unique UNIQUE (workspace_id, assignment_id, student_id, attempt_number)
);
CREATE UNIQUE INDEX attempt_single_in_progress
    ON attempt.attempts(workspace_id, assignment_id, student_id) WHERE status = 'IN_PROGRESS';
CREATE INDEX attempt_student_assignment ON attempt.attempts(student_id, assignment_id);
CREATE INDEX attempt_assessment_activity ON attempt.attempts(workspace_id, assessment_id);

CREATE TABLE attempt.attempt_items (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    position INT NOT NULL CHECK (position BETWEEN 1 AND 200),
    question_id UUID NOT NULL,
    question_version INT NOT NULL CHECK (question_version > 0),
    points NUMERIC(6,2) NOT NULL CHECK (points > 0 AND points <= 100),
    answer_order JSONB NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(answer_order) = 'array'),
    PRIMARY KEY (workspace_id, attempt_id, position),
    UNIQUE (workspace_id, attempt_id, question_id),
    FOREIGN KEY (workspace_id, attempt_id) REFERENCES attempt.attempts(workspace_id, id) ON DELETE RESTRICT
);

CREATE FUNCTION attempt.reject_attempt_snapshot_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME = 'attempts' AND TG_OP = 'UPDATE' THEN
        IF (to_jsonb(NEW) - 'status') = (to_jsonb(OLD) - 'status') THEN
            IF OLD.status = 'IN_PROGRESS' AND NEW.status = 'EXPIRED' THEN
                RETURN NEW;
            END IF;
            RAISE EXCEPTION 'Invalid attempt status transition';
        END IF;
    END IF;
    RAISE EXCEPTION 'Attempt snapshots are immutable';
END;
$$;

CREATE TRIGGER immutable_attempt_snapshot BEFORE UPDATE OR DELETE ON attempt.attempts
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();

CREATE TRIGGER immutable_attempt_items BEFORE UPDATE OR DELETE ON attempt.attempt_items
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();
