CREATE TABLE platform.audit_trail (
  id UUID PRIMARY KEY,
  occurred_at TIMESTAMPTZ NOT NULL,
  source VARCHAR(32) NOT NULL CHECK (source IN ('PLATFORM_ADMIN','ACCESS_CONTROL','MEMBERSHIP','PLAN','SUBSCRIPTION','ACTIVE_STUDENT','FEATURE_FLAG')),
  action VARCHAR(64) NOT NULL CHECK (action ~ '^[A-Z][A-Z0-9_]{2,63}$'),
  actor_account_id UUID NOT NULL,          -- không FK: giữ được khi ẩn danh hóa (ADR-008)
  tenant_id UUID,                          -- không FK
  target_type VARCHAR(40) NOT NULL CHECK (target_type ~ '^[A-Z][A-Z_]{2,39}$'),
  target_id VARCHAR(64) NOT NULL,
  correlation_id VARCHAR(128) NOT NULL,
  reason VARCHAR(500) CHECK (reason IS NULL OR length(btrim(reason)) > 0),
  changes JSONB NOT NULL,                  -- {"previous": {...} | null, "next": {...}}
  CONSTRAINT audit_trail_changes_size CHECK (octet_length(changes::text) <= 16384)
);
CREATE INDEX audit_trail_time_idx ON platform.audit_trail (occurred_at DESC, id DESC);
CREATE INDEX audit_trail_correlation_idx ON platform.audit_trail (correlation_id, occurred_at, id);
CREATE INDEX audit_trail_target_idx ON platform.audit_trail (target_id, occurred_at DESC, id DESC);
CREATE INDEX audit_trail_tenant_idx ON platform.audit_trail (tenant_id, occurred_at DESC, id DESC) WHERE tenant_id IS NOT NULL;
CREATE INDEX audit_trail_actor_idx ON platform.audit_trail (actor_account_id, occurred_at DESC);
CREATE TRIGGER audit_trail_append_only BEFORE UPDATE OR DELETE ON platform.audit_trail
  FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();
CREATE INDEX domain_event_outbox_correlation_idx ON platform.domain_event_outbox (correlation_id, created_at) WHERE correlation_id IS NOT NULL;
CREATE INDEX domain_event_outbox_aggregate_idx ON platform.domain_event_outbox (aggregate_id, created_at);
COMMENT ON TABLE platform.audit_trail IS 'Append-only, audit xuyên context TM-112';
