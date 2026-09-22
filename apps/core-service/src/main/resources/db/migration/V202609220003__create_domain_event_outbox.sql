CREATE TABLE platform.domain_event_outbox (
    event_id uuid PRIMARY KEY,
    topic varchar(255) NOT NULL,
    partition_key varchar(255) NOT NULL,
    event_type varchar(255) NOT NULL,
    tenant_id uuid NOT NULL,
    aggregate_id uuid NOT NULL,
    payload text NOT NULL,
    status varchar(32) NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL,
    last_error varchar(500),
    created_at timestamptz NOT NULL,
    published_at timestamptz,
    CONSTRAINT domain_event_outbox_status_check
        CHECK (status IN ('PENDING', 'PUBLISHED', 'DEAD_LETTERED'))
);

CREATE INDEX domain_event_outbox_pending_idx
    ON platform.domain_event_outbox (status, next_attempt_at, created_at);

CREATE INDEX domain_event_outbox_tenant_aggregate_idx
    ON platform.domain_event_outbox (tenant_id, aggregate_id, created_at);
