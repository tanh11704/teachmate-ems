ALTER TABLE classroom.classrooms ADD COLUMN academic_year VARCHAR(9)
    CHECK (academic_year ~ '^[0-9]{4}-[0-9]{4}$'
        AND split_part(academic_year, '-', 2)::int = split_part(academic_year, '-', 1)::int + 1);
CREATE INDEX idx_classrooms_workspace_academic_year ON classroom.classrooms(workspace_id, academic_year);

CREATE TABLE classroom.enrollment_periods (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    enrollment_id UUID NOT NULL REFERENCES classroom.enrollments(id) ON DELETE CASCADE,
    started_at TIMESTAMPTZ NOT NULL,
    started_by UUID,
    ended_at TIMESTAMPTZ,
    end_status VARCHAR(16) CHECK (end_status IN ('REMOVED', 'WITHDRAWN')),
    ended_by UUID,
    CHECK ((ended_at IS NULL) = (end_status IS NULL)),
    CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE UNIQUE INDEX uq_enrollment_periods_open ON classroom.enrollment_periods(enrollment_id) WHERE ended_at IS NULL;
CREATE INDEX idx_enrollment_periods_workspace_enrollment ON classroom.enrollment_periods(workspace_id, enrollment_id, started_at, id);
COMMENT ON TABLE classroom.enrollment_periods IS 'Append-only enrollment history: an open period can be closed once; closed periods are immutable. Not an access grant.';
COMMENT ON COLUMN classroom.enrollment_periods.started_by IS 'Pseudonymous actor account ID.';
COMMENT ON COLUMN classroom.enrollment_periods.ended_by IS 'Pseudonymous actor account ID.';

-- Legacy lifecycle transitions overwrote earlier status changes. Only the latest known stint
-- can be backfilled: reactivated ACTIVE rows start at status_changed_at; earlier ends are unknowable.
INSERT INTO classroom.enrollment_periods (id, workspace_id, enrollment_id, started_at, started_by, ended_at, end_status, ended_by)
SELECT gen_random_uuid(), workspace_id, id,
    CASE WHEN status = 'ACTIVE' THEN coalesce(status_changed_at, joined_at) ELSE joined_at END,
    CASE WHEN status = 'ACTIVE' AND status_changed_at IS NOT NULL THEN status_changed_by ELSE student_id END,
    CASE WHEN status = 'ACTIVE' THEN NULL ELSE coalesce(status_changed_at, joined_at) END,
    CASE WHEN status = 'ACTIVE' THEN NULL ELSE status END,
    CASE WHEN status = 'ACTIVE' THEN NULL ELSE status_changed_by END
FROM classroom.enrollments;
