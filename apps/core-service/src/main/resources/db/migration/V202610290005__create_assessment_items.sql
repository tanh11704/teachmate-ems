ALTER TABLE assessment.assessments
    ADD COLUMN items_version INTEGER NOT NULL DEFAULT 0 CHECK (items_version >= 0);

CREATE TABLE assessment.assessment_items (
    workspace_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    position INTEGER NOT NULL CHECK (position BETWEEN 1 AND 200),
    question_id UUID NOT NULL,
    question_version INTEGER NOT NULL CHECK (question_version > 0),
    points NUMERIC(6,2) NOT NULL CHECK (points > 0 AND points <= 100),
    added_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    added_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (workspace_id, assessment_id, position),
    UNIQUE (workspace_id, assessment_id, question_id),
    FOREIGN KEY (workspace_id, assessment_id)
        REFERENCES assessment.assessments(workspace_id, id) ON DELETE CASCADE
);
