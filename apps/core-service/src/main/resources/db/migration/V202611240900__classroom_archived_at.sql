ALTER TABLE classroom.classrooms ADD COLUMN archived_at TIMESTAMPTZ;

UPDATE classroom.classrooms SET archived_at = updated_at WHERE status = 'ARCHIVED';

ALTER TABLE classroom.classrooms ADD CONSTRAINT ck_classrooms_archived_at
    CHECK ((status = 'ARCHIVED') = (archived_at IS NOT NULL));

COMMENT ON COLUMN classroom.classrooms.archived_at IS
    'Time the class was archived; legacy archived classes use their last update time.';
