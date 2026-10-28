ALTER TABLE questionbank.questions
  DROP CONSTRAINT questions_lifecycle_check,
  ADD CONSTRAINT questions_lifecycle_check CHECK (
    lifecycle IN ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED')
  );

ALTER TABLE questionbank.question_audit
  DROP CONSTRAINT question_audit_action_check,
  ADD CONSTRAINT question_audit_action_check CHECK (action IN ('CREATED', 'UPDATED', 'TRANSITIONED')),
  ADD COLUMN lifecycle VARCHAR(16) CHECK (lifecycle IN ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED')),
  ADD COLUMN from_lifecycle VARCHAR(16) CHECK (from_lifecycle IN ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED')),
  ADD COLUMN to_lifecycle VARCHAR(16) CHECK (to_lifecycle IN ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED')),
  ADD CONSTRAINT question_audit_transition_check CHECK (
    (action = 'TRANSITIONED' AND from_lifecycle IS NOT NULL AND to_lifecycle IS NOT NULL
      AND lifecycle IS NOT NULL AND lifecycle = to_lifecycle AND from_lifecycle <> to_lifecycle)
    OR (action <> 'TRANSITIONED' AND from_lifecycle IS NULL AND to_lifecycle IS NULL)
  );

COMMENT ON COLUMN questionbank.questions.lifecycle IS
  'PRIVATE: DRAFT -> READY -> ARCHIVED; ORGANIZATION/PLATFORM: DRAFT -> REVIEW -> APPROVED -> ARCHIVED. Only PRIVATE READY and ORGANIZATION/PLATFORM APPROVED are distributable.';
COMMENT ON COLUMN questionbank.question_audit.lifecycle IS
  'Lifecycle at this revision; NULL for audit rows recorded before TM-49.';
COMMENT ON COLUMN questionbank.question_audit.from_lifecycle IS
  'Previous lifecycle for TRANSITIONED actions only.';
COMMENT ON COLUMN questionbank.question_audit.to_lifecycle IS
  'Target lifecycle for TRANSITIONED actions only.';

-- Keep TM-48's publication guard aligned with the ownership-aware domain policy.
-- Historical publications remain pinned; no existing revision or publication is rewritten.
CREATE OR REPLACE FUNCTION questionbank.require_ready_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM questionbank.question_revisions r
   WHERE r.workspace_id=NEW.workspace_id AND r.question_id=NEW.question_id AND r.version=NEW.version
   AND ((r.snapshot->>'visibility'='PRIVATE' AND r.snapshot->>'lifecycle'='READY')
     OR (r.snapshot->>'visibility' IN ('ORGANIZATION','PLATFORM') AND r.snapshot->>'lifecycle'='APPROVED'))) THEN
   RAISE EXCEPTION 'Only distributable revisions may be published' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END;
$$;
COMMENT ON FUNCTION questionbank.require_ready_revision() IS
  'Ownership-aware publication guard; retains the function name used by the TM-48 trigger.';
