ALTER TABLE platform.domain_event_outbox ADD COLUMN correlation_id varchar(128);
ALTER TABLE platform.domain_event_outbox DROP CONSTRAINT domain_event_outbox_status_check;
ALTER TABLE platform.domain_event_outbox ADD CONSTRAINT domain_event_outbox_status_check
    CHECK (status IN ('PENDING', 'FAILED', 'PUBLISHED', 'DEAD_LETTERED'));
COMMENT ON COLUMN platform.domain_event_outbox.status IS 'FAILED means awaiting delivery to the dead-letter topic';
COMMENT ON COLUMN platform.domain_event_outbox.correlation_id IS 'Correlation ID; null for legacy events';
