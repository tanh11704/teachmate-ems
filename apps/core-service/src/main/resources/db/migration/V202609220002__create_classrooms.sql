CREATE TABLE classroom.classrooms (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    created_by UUID NOT NULL REFERENCES identity.accounts(id),
    name VARCHAR(160) NOT NULL,
    subject VARCHAR(120) NOT NULL,
    grade_level VARCHAR(80),
    join_code VARCHAR(8) NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_classrooms_workspace_created
    ON classroom.classrooms(workspace_id, created_at DESC);

COMMENT ON TABLE classroom.classrooms IS
    'Classes owned by a personal or organization workspace';
COMMENT ON COLUMN classroom.classrooms.join_code IS
    'Human-friendly code used by learners to join a class';
