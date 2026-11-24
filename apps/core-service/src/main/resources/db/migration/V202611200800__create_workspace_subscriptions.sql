CREATE TABLE subscription.subscriptions (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
    subscriber_kind VARCHAR(16) NOT NULL CHECK (subscriber_kind IN ('PERSONAL', 'ORGANIZATION')),
    plan_id UUID NOT NULL REFERENCES subscription.plans(id) ON DELETE RESTRICT,
    status VARCHAR(16) NOT NULL CHECK (status IN ('TRIAL', 'ACTIVE', 'PAUSED', 'EXPIRED', 'CANCELLED')),
    term_starts_at TIMESTAMPTZ NOT NULL,
    term_ends_at TIMESTAMPTZ NOT NULL CHECK (term_ends_at > term_starts_at),
    ended_at TIMESTAMPTZ,
    revision INT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CHECK ((status IN ('EXPIRED', 'CANCELLED')) = (ended_at IS NOT NULL))
);
CREATE UNIQUE INDEX ux_subscriptions_open ON subscription.subscriptions (workspace_id)
    WHERE status IN ('TRIAL', 'ACTIVE', 'PAUSED');
CREATE INDEX subscriptions_expiry_idx ON subscription.subscriptions (status, term_ends_at)
    WHERE status IN ('TRIAL', 'ACTIVE', 'PAUSED');

CREATE TABLE subscription.subscription_invoices (
    id UUID PRIMARY KEY,
    subscription_id UUID NOT NULL REFERENCES subscription.subscriptions(id) ON DELETE RESTRICT,
    period_starts_at TIMESTAMPTZ NOT NULL,
    period_ends_at TIMESTAMPTZ NOT NULL CHECK (period_ends_at > period_starts_at),
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'PAID', 'VOID')),
    amount_vnd BIGINT CHECK (amount_vnd >= 0),
    payment_reference VARCHAR(100),
    note VARCHAR(500),
    recorded_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    recorded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CHECK ((status = 'PAID') = (payment_reference IS NOT NULL)),
    CHECK (payment_reference IS NULL OR length(btrim(payment_reference)) BETWEEN 1 AND 100),
    CHECK ((status = 'PENDING') = (recorded_at IS NULL)),
    CHECK ((status = 'PENDING') = (recorded_by IS NULL)),
    CHECK (status <> 'VOID' OR note IS NOT NULL),
    UNIQUE (subscription_id, period_starts_at)
);

CREATE TABLE subscription.subscription_changes (
    id UUID PRIMARY KEY,
    subscription_id UUID NOT NULL REFERENCES subscription.subscriptions(id) ON DELETE RESTRICT,
    workspace_id UUID NOT NULL,
    actor_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    change_type VARCHAR(40) NOT NULL CHECK (change_type IN (
        'TRIAL_STARTED', 'ACTIVATED', 'RENEWED', 'PAUSED', 'RESUMED',
        'CANCELLED', 'EXPIRED', 'PAYMENT_RECORDED', 'INVOICE_VOIDED'
    )),
    from_status VARCHAR(16),
    to_status VARCHAR(16) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    previous_value JSONB,
    new_value JSONB NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX subscription_changes_subscription_idx
    ON subscription.subscription_changes (subscription_id, changed_at DESC, id DESC);
CREATE INDEX subscription_changes_workspace_idx
    ON subscription.subscription_changes (workspace_id, changed_at DESC);

CREATE FUNCTION subscription.reject_lifecycle_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Bản ghi đăng ký hoặc hóa đơn không cho phép thay đổi này' USING ERRCODE = 'P0001';
END;
$$;
CREATE TRIGGER subscriptions_reject_delete BEFORE DELETE ON subscription.subscriptions
    FOR EACH ROW EXECUTE FUNCTION subscription.reject_lifecycle_mutation();
CREATE TRIGGER subscriptions_protect_ended BEFORE UPDATE ON subscription.subscriptions
    FOR EACH ROW WHEN (OLD.status IN ('EXPIRED', 'CANCELLED'))
    EXECUTE FUNCTION subscription.reject_lifecycle_mutation();
CREATE TRIGGER subscription_invoices_reject_delete BEFORE DELETE ON subscription.subscription_invoices
    FOR EACH ROW EXECUTE FUNCTION subscription.reject_lifecycle_mutation();
CREATE TRIGGER subscription_invoices_protect_settled BEFORE UPDATE ON subscription.subscription_invoices
    FOR EACH ROW WHEN (OLD.status <> 'PENDING')
    EXECUTE FUNCTION subscription.reject_lifecycle_mutation();
CREATE TRIGGER subscription_changes_append_only BEFORE UPDATE OR DELETE ON subscription.subscription_changes
    FOR EACH ROW EXECUTE FUNCTION identity.reject_audit_mutation();
