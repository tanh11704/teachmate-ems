ALTER TABLE questionbank.questions
    ADD COLUMN subject VARCHAR(120),
    ADD COLUMN lifecycle VARCHAR(16);

UPDATE questionbank.questions
SET subject = 'Chưa phân loại',
    lifecycle = 'DRAFT';

ALTER TABLE questionbank.questions
    ALTER COLUMN subject SET NOT NULL,
    ALTER COLUMN lifecycle SET NOT NULL,
    ADD CONSTRAINT questions_lifecycle_check CHECK (
        lifecycle IN ('DRAFT', 'READY', 'ARCHIVED')
    );

CREATE INDEX idx_questions_workspace_subject
    ON questionbank.questions(workspace_id, lower(subject));

CREATE INDEX idx_questions_workspace_lifecycle
    ON questionbank.questions(workspace_id, lifecycle, updated_at DESC);

CREATE INDEX idx_question_concepts_question_lower_concept
    ON questionbank.question_concepts(question_id, lower(concept));

COMMENT ON COLUMN questionbank.questions.subject IS
    'Teacher-facing subject label used for discovery until the curriculum catalog is available';
COMMENT ON COLUMN questionbank.questions.lifecycle IS
    'Private question lifecycle: DRAFT, READY or ARCHIVED';
