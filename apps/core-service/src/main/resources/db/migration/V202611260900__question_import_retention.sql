ALTER TABLE questionbank.question_imports
    ADD COLUMN completed_at TIMESTAMPTZ,
    ADD COLUMN source_purged_at TIMESTAMPTZ;
-- Earlier versions did not store transition time; updated_at is the best retained evidence.
UPDATE questionbank.question_imports SET completed_at = updated_at WHERE status = 'COMPLETED';
ALTER TABLE questionbank.question_imports DROP CONSTRAINT question_import_status;
ALTER TABLE questionbank.question_imports ADD CONSTRAINT question_import_status
    CHECK (status IN ('QUEUED','PROCESSING','REVIEW_REQUIRED','COMPLETED','FAILED','EXPIRED'));
CREATE INDEX idx_question_import_retention ON questionbank.question_imports(status, updated_at)
    WHERE source_purged_at IS NULL;
