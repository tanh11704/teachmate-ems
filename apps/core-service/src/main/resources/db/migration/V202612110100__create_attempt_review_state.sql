CREATE TABLE attempt.attempt_open_reviews (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    PRIMARY KEY (workspace_id, attempt_id),
    FOREIGN KEY (workspace_id, attempt_id)
        REFERENCES attempt.attempts(workspace_id, id) ON DELETE RESTRICT
);

CREATE TABLE attempt.attempt_question_flags (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    question_id UUID NOT NULL,
    PRIMARY KEY (workspace_id, attempt_id, question_id),
    FOREIGN KEY (workspace_id, attempt_id, question_id)
        REFERENCES attempt.attempt_items(workspace_id, attempt_id, question_id) ON DELETE RESTRICT
);
