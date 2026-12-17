ALTER TABLE notification.notices
    DROP CONSTRAINT notification_notice_kind_content,
    ADD CONSTRAINT notification_notice_kind_content CHECK (
        (kind = 'ASSIGNMENT' AND assignment_id IS NOT NULL AND title IS NULL AND body IS NULL)
        OR (kind = 'MODERATION' AND assignment_id IS NULL AND title IS NOT NULL
            AND body IS NOT NULL AND email_status = 'SKIPPED' AND attempts = 0 AND in_app_visible)
        OR (kind = 'RESULT' AND assignment_id IS NOT NULL AND title IS NOT NULL
            AND body IS NOT NULL AND email_status = 'SKIPPED' AND attempts = 0)
    );
