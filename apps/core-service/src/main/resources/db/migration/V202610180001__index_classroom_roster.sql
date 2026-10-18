CREATE INDEX idx_enrollments_workspace_classroom_joined
    ON classroom.enrollments(workspace_id, classroom_id, joined_at, id);
