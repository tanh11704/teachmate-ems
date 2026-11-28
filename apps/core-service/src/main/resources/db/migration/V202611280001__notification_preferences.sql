CREATE TABLE notification.preferences (
 account_id UUID NOT NULL,
 type VARCHAR(16) NOT NULL CHECK (type IN ('ASSIGNMENT','RESULT','RISK','REPORT')),
 in_app BOOLEAN NOT NULL DEFAULT TRUE,
 email BOOLEAN NOT NULL DEFAULT FALSE,
 email_since TIMESTAMPTZ NOT NULL,
 PRIMARY KEY(account_id,type)
);
-- Preserve existing explicit assignment consent and its effective time. No backfill delivery.
INSERT INTO notification.preferences(account_id,type,in_app,email,email_since)
 SELECT account_id,'ASSIGNMENT',TRUE,email_opt_in,updated_at FROM notification.assignment_email_preferences;
ALTER TABLE notification.notices ADD COLUMN in_app_visible BOOLEAN NOT NULL DEFAULT TRUE;
-- Retain hidden rows for event/recipient deduplication. Do not recreate them on opt-in.
