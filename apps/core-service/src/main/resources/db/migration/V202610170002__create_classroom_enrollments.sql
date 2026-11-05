ALTER TABLE classroom.classrooms
    ADD COLUMN capacity INTEGER CHECK (capacity > 0),
    ADD COLUMN join_code_expires_at TIMESTAMPTZ,
    ADD COLUMN consent_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT uq_classrooms_workspace_id UNIQUE (workspace_id, id);

CREATE TABLE classroom.enrollments (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    classroom_id UUID NOT NULL,
    student_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE')),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (workspace_id, classroom_id) REFERENCES classroom.classrooms(workspace_id, id) ON DELETE CASCADE,
    UNIQUE (workspace_id, classroom_id, student_id)
);
CREATE INDEX idx_enrollments_student ON classroom.enrollments(student_id);

-- Server-side approval boundary for the consent module; never writable by the learner API.
CREATE TABLE classroom.join_consents (
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    approved_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    approved_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    PRIMARY KEY (workspace_id, student_id)
);
