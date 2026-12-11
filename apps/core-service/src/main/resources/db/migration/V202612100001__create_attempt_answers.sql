CREATE TABLE attempt.attempt_answers (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    question_id UUID NOT NULL,
    answer JSONB CHECK (answer IS NULL OR jsonb_typeof(answer) = 'object'),
    version INT NOT NULL DEFAULT 1 CHECK (version > 0),
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (workspace_id, attempt_id, question_id),
    FOREIGN KEY (workspace_id, attempt_id, question_id)
        REFERENCES attempt.attempt_items(workspace_id, attempt_id, question_id) ON DELETE RESTRICT
);
