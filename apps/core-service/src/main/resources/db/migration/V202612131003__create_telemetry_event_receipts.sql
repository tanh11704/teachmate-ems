CREATE SCHEMA telemetry;

CREATE TABLE telemetry.event_receipts (
    event_id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    attempt_id UUID NOT NULL,
    student_id UUID NOT NULL,
    event_type VARCHAR(64) NOT NULL CHECK (event_type IN (
        'question.opened', 'answer.selected', 'answer.changed',
        'question.flagged', 'question.revisited', 'question.skipped'
    )),
    occurred_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    correlation_id VARCHAR(128)
);

CREATE INDEX idx_telemetry_receipts_workspace_attempt
    ON telemetry.event_receipts (workspace_id, attempt_id);
