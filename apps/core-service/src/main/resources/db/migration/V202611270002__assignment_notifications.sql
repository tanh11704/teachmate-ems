CREATE SCHEMA IF NOT EXISTS notification;

-- Source workspace is retained for eligibility and deduplication. Inbox/preference ownership is
-- the authenticated account (like classroom invitations), independent of its login workspace.
CREATE TABLE notification.assignment_email_preferences (
    account_id UUID PRIMARY KEY,
    email_opt_in BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE notification.notices (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    recipient_id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ,
    email_status VARCHAR(16) NOT NULL CHECK (email_status IN ('SKIPPED','PENDING','SENT','FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT notification_event_recipient UNIQUE(workspace_id, event_id, recipient_id)
);
CREATE INDEX notification_inbox ON notification.notices(recipient_id, created_at DESC, id DESC);
CREATE INDEX notification_email_pending ON notification.notices(next_attempt_at, id) WHERE email_status = 'PENDING';
-- No cross-context foreign keys: assignment/account lifecycle is checked through public ports.
