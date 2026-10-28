ALTER TABLE assessment.assessments
    ADD COLUMN type VARCHAR(32) NOT NULL DEFAULT 'QUIZ'
        CHECK (type IN ('QUIZ', 'HOMEWORK', 'DIAGNOSTIC', 'MOCK', 'DRILL')),
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'PUBLISHED')),
    ADD COLUMN owner_id UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT;

UPDATE assessment.assessments a
SET owner_id = s.created_by
FROM assessment.policy_snapshots s
WHERE s.workspace_id = a.workspace_id AND s.assessment_id = a.id AND s.version = 1;

ALTER TABLE assessment.assessments
    ALTER COLUMN owner_id SET NOT NULL,
    ALTER COLUMN type DROP DEFAULT,
    ALTER COLUMN status DROP DEFAULT;

-- Zero explicitly means no per-attempt duration limit; closes_at still bounds the deadline.
ALTER TABLE assessment.policy_snapshots
    DROP CONSTRAINT policy_snapshots_duration_seconds_check,
    ADD CONSTRAINT policy_snapshots_duration_seconds_check
        CHECK (duration_seconds BETWEEN 0 AND 604800);
