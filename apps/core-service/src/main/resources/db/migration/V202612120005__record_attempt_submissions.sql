ALTER TABLE attempt.attempts DROP CONSTRAINT attempts_status_check;
ALTER TABLE attempt.attempts ADD CHECK (status IN ('IN_PROGRESS', 'EXPIRED', 'SUBMITTED'));

CREATE OR REPLACE FUNCTION attempt.reject_attempt_snapshot_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME = 'attempts' AND TG_OP = 'UPDATE' THEN
        IF (to_jsonb(NEW) - 'status') = (to_jsonb(OLD) - 'status') THEN
            IF (OLD.status = 'IN_PROGRESS' AND NEW.status IN ('EXPIRED', 'SUBMITTED'))
                OR (OLD.status = 'EXPIRED' AND NEW.status = 'SUBMITTED') THEN
                RETURN NEW;
            END IF;
            RAISE EXCEPTION 'Invalid attempt status transition';
        END IF;
    END IF;
    RAISE EXCEPTION 'Attempt snapshots are immutable';
END;
$$;

CREATE TABLE attempt.submission_receipts (
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    idempotency_key UUID NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL,
    correlation_id TEXT NOT NULL,
    PRIMARY KEY (workspace_id, attempt_id),
    FOREIGN KEY (workspace_id, attempt_id) REFERENCES attempt.attempts(workspace_id, id) ON DELETE RESTRICT
);

CREATE TRIGGER immutable_submission_receipt BEFORE UPDATE OR DELETE ON attempt.submission_receipts
FOR EACH ROW EXECUTE FUNCTION attempt.reject_attempt_snapshot_mutation();
