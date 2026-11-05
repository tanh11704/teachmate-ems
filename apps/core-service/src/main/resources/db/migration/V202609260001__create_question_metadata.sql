CREATE TABLE questionbank.questions (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    author_id UUID NOT NULL REFERENCES identity.accounts(id),
    content TEXT NOT NULL,
    difficulty VARCHAR(16) NOT NULL CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    expected_time_seconds INTEGER NOT NULL CHECK (expected_time_seconds BETWEEN 10 AND 7200),
    cognitive_level VARCHAR(16) NOT NULL CHECK (
        cognitive_level IN ('REMEMBER', 'UNDERSTAND', 'APPLY', 'ANALYZE', 'EVALUATE', 'CREATE')
    ),
    source VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE questionbank.question_concepts (
    question_id UUID NOT NULL REFERENCES questionbank.questions(id) ON DELETE CASCADE,
    concept VARCHAR(120) NOT NULL,
    PRIMARY KEY (question_id, concept)
);

CREATE INDEX idx_questions_workspace_updated
    ON questionbank.questions(workspace_id, updated_at DESC);
CREATE INDEX idx_questions_workspace_difficulty
    ON questionbank.questions(workspace_id, difficulty);
CREATE INDEX idx_questions_workspace_cognitive_level
    ON questionbank.questions(workspace_id, cognitive_level);
CREATE INDEX idx_question_concepts_concept
    ON questionbank.question_concepts(concept);

COMMENT ON TABLE questionbank.questions IS
    'Workspace-owned questions with reusable pedagogical metadata and immutable authorship';
COMMENT ON TABLE questionbank.question_concepts IS
    'Free-form concept tags pending canonical curriculum mapping';
