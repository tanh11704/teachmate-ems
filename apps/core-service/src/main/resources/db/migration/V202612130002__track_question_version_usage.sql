-- An attempt snapshot has at most one immutable version of each question.
-- The same item key therefore also identifies the version for each recorded fact.
CREATE TABLE attempt.question_exposures (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    question_id UUID NOT NULL,
    event_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (workspace_id, attempt_id, question_id),
    UNIQUE (workspace_id, event_id),
    FOREIGN KEY (workspace_id, attempt_id, question_id)
        REFERENCES attempt.attempt_items (workspace_id, attempt_id, question_id) ON DELETE RESTRICT
);

CREATE TABLE attempt.question_submission_answers (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    question_id UUID NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (workspace_id, attempt_id, question_id),
    FOREIGN KEY (workspace_id, attempt_id, question_id)
        REFERENCES attempt.attempt_items (workspace_id, attempt_id, question_id) ON DELETE RESTRICT
);

CREATE INDEX idx_attempt_items_question_version
    ON attempt.attempt_items (workspace_id, question_id, question_version, attempt_id);

CREATE INDEX idx_question_publications_version
    ON questionbank.question_publications (workspace_id, question_id, version);
