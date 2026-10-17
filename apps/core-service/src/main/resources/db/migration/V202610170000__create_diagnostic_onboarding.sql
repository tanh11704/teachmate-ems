CREATE SCHEMA IF NOT EXISTS assessment;
CREATE TABLE assessment.diagnostics (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id),
    student_id UUID NOT NULL REFERENCES identity.accounts(id),
    student_email VARCHAR(254) NOT NULL,
    teacher_id UUID NOT NULL REFERENCES identity.accounts(id),
    subject VARCHAR(120) NOT NULL,
    concepts JSONB NOT NULL CHECK (jsonb_array_length(concepts) BETWEEN 1 AND 12),
    items JSONB NOT NULL CHECK (jsonb_array_length(items) BETWEEN 3 AND 36),
    answers JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    CHECK (completed_at IS NULL OR completed_at >= created_at)
);
CREATE INDEX diagnostics_workspace_student_idx ON assessment.diagnostics(workspace_id, student_id, created_at DESC);
