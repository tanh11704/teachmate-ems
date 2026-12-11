ALTER TABLE classroom.enrollments
    ADD CONSTRAINT uq_enrollments_workspace_classroom_id UNIQUE (workspace_id, classroom_id, id);

CREATE TABLE classroom.student_groups (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    classroom_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL CHECK (btrim(name) <> ''),
    created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    updated_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (workspace_id, classroom_id) REFERENCES classroom.classrooms(workspace_id, id) ON DELETE CASCADE,
    UNIQUE (workspace_id, classroom_id, id)
);
CREATE UNIQUE INDEX uq_student_group_name ON classroom.student_groups(workspace_id, classroom_id, lower(name));

CREATE TABLE classroom.student_group_members (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    classroom_id UUID NOT NULL,
    group_id UUID NOT NULL,
    enrollment_id UUID NOT NULL,
    student_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    added_at TIMESTAMPTZ NOT NULL,
    added_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    removed_at TIMESTAMPTZ,
    removed_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, classroom_id, group_id) REFERENCES classroom.student_groups(workspace_id, classroom_id, id) ON DELETE CASCADE,
    FOREIGN KEY (workspace_id, classroom_id, enrollment_id) REFERENCES classroom.enrollments(workspace_id, classroom_id, id) ON DELETE CASCADE,
    CHECK (removed_at IS NULL OR removed_at >= added_at),
    CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);
CREATE UNIQUE INDEX uq_student_group_active_member ON classroom.student_group_members(group_id, enrollment_id) WHERE removed_at IS NULL;
CREATE INDEX idx_student_group_members_group ON classroom.student_group_members(workspace_id, group_id, added_at, id);
