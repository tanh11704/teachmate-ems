ALTER TABLE notification.notices
    ALTER COLUMN assignment_id DROP NOT NULL,
    ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'ASSIGNMENT',
    ADD COLUMN title VARCHAR(120),
    ADD COLUMN body VARCHAR(500),
    ADD CONSTRAINT notification_notice_kind_content CHECK (
        (kind = 'ASSIGNMENT' AND assignment_id IS NOT NULL AND title IS NULL AND body IS NULL)
        OR (kind = 'MODERATION' AND assignment_id IS NULL AND title IS NOT NULL
            AND body IS NOT NULL AND email_status = 'SKIPPED' AND attempts = 0 AND in_app_visible)
    );

CREATE INDEX notification_moderation_inbox ON notification.notices
    (recipient_id, created_at DESC, id DESC) WHERE kind = 'MODERATION';

-- Durable queue for the separate LOCK email. Inbox rows retain email_status=SKIPPED.
-- Retain only account/decision IDs and delivery metadata. Resolve the mailbox at send time.
CREATE TABLE notification.moderation_lock_emails (
    decision_id UUID PRIMARY KEY,
    recipient_id UUID NOT NULL,
    appeal_deadline TIMESTAMPTZ NOT NULL,
    correlation_id VARCHAR(128) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED','SKIPPED')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX notification_moderation_lock_pending ON notification.moderation_lock_emails
    (next_attempt_at, decision_id) WHERE status = 'PENDING';
