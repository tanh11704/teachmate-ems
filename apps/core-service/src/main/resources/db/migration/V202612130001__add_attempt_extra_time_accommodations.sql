CREATE FUNCTION assessment.max_extra_time_seconds(duration_seconds INTEGER)
RETURNS INTEGER LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE AS $$
    SELECT CASE WHEN duration_seconds = 0 THEN 86400 ELSE duration_seconds END
$$;

CREATE TABLE assessment.assignment_accommodation_revisions (
    id UUID PRIMARY KEY,
    revision_number BIGINT GENERATED ALWAYS AS IDENTITY,
    workspace_id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    student_id UUID NOT NULL,
    previous_extra_time_seconds INTEGER NOT NULL CHECK (previous_extra_time_seconds >= 0),
    extra_time_seconds INTEGER NOT NULL CHECK (extra_time_seconds >= 0),
    reason TEXT NOT NULL CHECK (length(btrim(reason)) > 0),
    configured_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    configured_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (workspace_id, assignment_id, student_id)
        REFERENCES assessment.assessment_assignment_recipients(workspace_id, assignment_id, student_id)
        ON DELETE RESTRICT,
    UNIQUE (workspace_id, assignment_id, student_id, id, extra_time_seconds)
);

CREATE INDEX assignment_accommodation_latest ON assessment.assignment_accommodation_revisions
    (workspace_id, assignment_id, student_id, revision_number DESC);

CREATE TRIGGER immutable_assignment_accommodation_revisions
    BEFORE UPDATE OR DELETE ON assessment.assignment_accommodation_revisions
    FOR EACH ROW EXECUTE FUNCTION assessment.reject_publication_mutation();

-- The original table-level deadline CHECK did not have an explicit name.
DO $$
DECLARE
    deadline_constraint TEXT;
BEGIN
    SELECT conname INTO STRICT deadline_constraint
    FROM pg_constraint
    WHERE conrelid = 'attempt.attempts'::regclass AND contype = 'c'
      AND pg_get_constraintdef(oid) LIKE '%started_at < deadline%deadline <= window_closes_at%';
    EXECUTE format('ALTER TABLE attempt.attempts DROP CONSTRAINT %I', deadline_constraint);
END;
$$;

ALTER TABLE attempt.attempts
    ADD COLUMN accommodation_revision_id UUID,
    ADD COLUMN extra_time_seconds INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT attempt_extra_time_valid CHECK (
        extra_time_seconds BETWEEN 0 AND assessment.max_extra_time_seconds(duration_seconds)
        AND (accommodation_revision_id IS NOT NULL OR extra_time_seconds = 0)
    ),
    ADD CONSTRAINT attempt_personal_deadline_valid CHECK (
        started_at < deadline AND deadline = (
            CASE WHEN duration_seconds = 0 THEN window_closes_at
                 ELSE LEAST(started_at + make_interval(secs => duration_seconds), window_closes_at)
            END
        ) + make_interval(secs => extra_time_seconds)
    ),
    ADD CONSTRAINT attempt_accommodation_revision_scope FOREIGN KEY (
        workspace_id, assignment_id, student_id, accommodation_revision_id, extra_time_seconds
    ) REFERENCES assessment.assignment_accommodation_revisions(
        workspace_id, assignment_id, student_id, id, extra_time_seconds
    ) ON DELETE RESTRICT;
