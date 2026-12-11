INSERT INTO identity.permissions (code, name, description)
VALUES ('QUESTION_PACK_REVIEW', 'Duyệt và phát hành gói câu hỏi',
  'Xác minh quyền phân phối, đặt giá, phát hành và gỡ gói câu hỏi của nền tảng.');

INSERT INTO identity.role_permissions (role, permission_code)
VALUES ('SYSTEM_ADMIN', 'QUESTION_PACK_REVIEW');

ALTER TABLE questionbank.question_pack_audit
  ADD COLUMN review_note VARCHAR(500),
  DROP CONSTRAINT question_pack_audit_action_check,
  DROP CONSTRAINT question_pack_audit_check,
  ADD CONSTRAINT question_pack_audit_action_check CHECK (action IN
    ('DRAFT_CREATED', 'DRAFT_UPDATED', 'ITEM_ADDED', 'ITEM_REMOVED', 'DECLARATION_UPDATED',
     'REVIEW_SUBMITTED', 'REVIEW_RETURNED')),
  ADD CONSTRAINT question_pack_audit_check CHECK (
    (action IN ('DRAFT_CREATED', 'DRAFT_UPDATED', 'REVIEW_SUBMITTED', 'REVIEW_RETURNED')
      AND draft_revision IS NOT NULL AND question_id IS NULL AND question_version IS NULL
      AND rights_basis IS NULL AND evidence_reference IS NULL)
    OR (action IN ('ITEM_ADDED', 'ITEM_REMOVED', 'DECLARATION_UPDATED') AND draft_revision IS NULL
      AND question_id IS NOT NULL AND question_version IS NOT NULL AND rights_basis IS NOT NULL
      AND evidence_reference IS NOT NULL)
  ),
  ADD CONSTRAINT question_pack_audit_review_note_check CHECK (
    (action = 'REVIEW_RETURNED' AND review_note IS NOT NULL AND length(btrim(review_note)) > 0)
    OR (action <> 'REVIEW_RETURNED' AND review_note IS NULL)
  );

CREATE SCHEMA marketplace;

CREATE TABLE marketplace.question_pack_listings (
  workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
  pack_id UUID NOT NULL,
  pack_version INTEGER NOT NULL CHECK (pack_version > 0),
  title VARCHAR(200) NOT NULL,
  subject VARCHAR(120) NOT NULL,
  question_count INTEGER NOT NULL CHECK (question_count > 0),
  cover_media_id UUID NOT NULL,
  status VARCHAR(16) NOT NULL CHECK (status IN ('PUBLISHED', 'UNLISTED')),
  current_price_version INTEGER NOT NULL CHECK (current_price_version > 0),
  published_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
  published_at TIMESTAMPTZ NOT NULL,
  unlisted_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
  unlisted_at TIMESTAMPTZ,
  unlist_reason VARCHAR(500),
  updated_at TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (workspace_id, pack_id),
  FOREIGN KEY (workspace_id, pack_id, pack_version)
    REFERENCES questionbank.question_pack_versions ON DELETE RESTRICT,
  CHECK ((status = 'PUBLISHED' AND unlisted_by IS NULL AND unlisted_at IS NULL AND unlist_reason IS NULL)
      OR (status = 'UNLISTED' AND unlisted_by IS NOT NULL AND unlisted_at IS NOT NULL
        AND unlist_reason IS NOT NULL AND length(btrim(unlist_reason)) > 0))
);

CREATE TABLE marketplace.question_pack_price_versions (
  id UUID PRIMARY KEY,
  workspace_id UUID NOT NULL,
  pack_id UUID NOT NULL,
  version INTEGER NOT NULL CHECK (version > 0),
  amount BIGINT NOT NULL CHECK (amount > 0),
  currency CHAR(3) NOT NULL CHECK (currency IN ('VND')),
  license_type VARCHAR(32) NOT NULL CHECK (license_type IN ('STANDARD')),
  license_terms VARCHAR(10000) NOT NULL CHECK (length(btrim(license_terms)) > 0),
  change_note VARCHAR(500),
  created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
  created_at TIMESTAMPTZ NOT NULL,
  UNIQUE (workspace_id, pack_id, version),
  FOREIGN KEY (workspace_id, pack_id)
    REFERENCES marketplace.question_pack_listings ON DELETE RESTRICT
);

ALTER TABLE marketplace.question_pack_listings
  ADD CONSTRAINT question_pack_current_price_fk
  FOREIGN KEY (workspace_id, pack_id, current_price_version)
  REFERENCES marketplace.question_pack_price_versions (workspace_id, pack_id, version)
  DEFERRABLE INITIALLY DEFERRED;

CREATE TABLE marketplace.question_pack_listing_audit (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  workspace_id UUID NOT NULL,
  pack_id UUID NOT NULL,
  actor_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
  occurred_at TIMESTAMPTZ NOT NULL,
  action VARCHAR(24) NOT NULL CHECK (action IN ('PUBLISHED', 'PRICE_VERSION_CREATED', 'UNLISTED')),
  price_version INTEGER NOT NULL,
  reason VARCHAR(500),
  FOREIGN KEY (workspace_id, pack_id, price_version)
    REFERENCES marketplace.question_pack_price_versions (workspace_id, pack_id, version) ON DELETE RESTRICT
);

CREATE INDEX question_pack_listing_audit_recent
  ON marketplace.question_pack_listing_audit (workspace_id, pack_id, occurred_at DESC);

CREATE INDEX question_pack_listings_catalog
  ON marketplace.question_pack_listings (workspace_id, status, published_at DESC, pack_id DESC);

CREATE FUNCTION marketplace.reject_question_pack_history_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'Question pack marketplace history is immutable' USING ERRCODE = '23514';
END;
$$;

CREATE FUNCTION marketplace.guard_question_pack_listing() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF OLD.status = 'UNLISTED' OR
    ROW(OLD.workspace_id, OLD.pack_id, OLD.pack_version, OLD.published_by, OLD.published_at,
      OLD.title, OLD.subject, OLD.question_count, OLD.cover_media_id) IS DISTINCT FROM
    ROW(NEW.workspace_id, NEW.pack_id, NEW.pack_version, NEW.published_by, NEW.published_at,
      NEW.title, NEW.subject, NEW.question_count, NEW.cover_media_id) THEN
    RAISE EXCEPTION 'Question pack listing publication is immutable' USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER question_pack_price_versions_append_only
  BEFORE UPDATE OR DELETE ON marketplace.question_pack_price_versions
  FOR EACH ROW EXECUTE FUNCTION marketplace.reject_question_pack_history_mutation();
CREATE TRIGGER question_pack_listing_audit_append_only
  BEFORE UPDATE OR DELETE ON marketplace.question_pack_listing_audit
  FOR EACH ROW EXECUTE FUNCTION marketplace.reject_question_pack_history_mutation();
CREATE TRIGGER question_pack_listings_no_delete
  BEFORE DELETE ON marketplace.question_pack_listings
  FOR EACH ROW EXECUTE FUNCTION marketplace.reject_question_pack_history_mutation();
CREATE TRIGGER question_pack_listings_guard
  BEFORE UPDATE ON marketplace.question_pack_listings
  FOR EACH ROW EXECUTE FUNCTION marketplace.guard_question_pack_listing();
