ALTER TABLE classroom.classrooms
    ADD COLUMN updated_at TIMESTAMPTZ;

UPDATE classroom.classrooms SET updated_at = created_at;

ALTER TABLE classroom.classrooms
    ALTER COLUMN updated_at SET NOT NULL,
    ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX idx_classrooms_workspace_status_created
    ON classroom.classrooms(workspace_id, status, created_at DESC);

COMMENT ON COLUMN classroom.classrooms.updated_at IS
    'Last lifecycle or profile update timestamp';
