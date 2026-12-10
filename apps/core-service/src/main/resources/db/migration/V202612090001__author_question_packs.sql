INSERT INTO identity.permissions (code, name, description)
VALUES ('QUESTION_PACK_AUTHOR', 'Biên soạn gói câu hỏi', 'Tạo và chỉnh sửa bản nháp gói câu hỏi của nền tảng.');

INSERT INTO identity.role_permissions (role, permission_code)
VALUES ('SYSTEM_ADMIN', 'QUESTION_PACK_AUTHOR');

ALTER TABLE platform.media_assets
  DROP CONSTRAINT ck_media_purpose,
  ADD CONSTRAINT ck_media_purpose
    CHECK (purpose IN ('ACCOUNT_AVATAR', 'ORGANIZATION_LOGO', 'QUESTION_CONTENT', 'QUESTION_PACK_COVER'));

-- Recognize lifecycle values for pack eligibility without adding new question transitions.
ALTER TABLE questionbank.questions
  DROP CONSTRAINT questions_lifecycle_check,
  ADD CONSTRAINT questions_lifecycle_check CHECK (lifecycle IN
    ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED', 'PILOT', 'CALIBRATED', 'PRODUCTION', 'RETIRED'));

ALTER TABLE questionbank.question_audit
  DROP CONSTRAINT question_audit_lifecycle_check,
  DROP CONSTRAINT question_audit_from_lifecycle_check,
  DROP CONSTRAINT question_audit_to_lifecycle_check,
  ADD CONSTRAINT question_audit_lifecycle_check CHECK (lifecycle IN
    ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED', 'PILOT', 'CALIBRATED', 'PRODUCTION', 'RETIRED')),
  ADD CONSTRAINT question_audit_from_lifecycle_check CHECK (from_lifecycle IN
    ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED', 'PILOT', 'CALIBRATED', 'PRODUCTION', 'RETIRED')),
  ADD CONSTRAINT question_audit_to_lifecycle_check CHECK (to_lifecycle IN
    ('DRAFT', 'READY', 'REVIEW', 'APPROVED', 'ARCHIVED', 'PILOT', 'CALIBRATED', 'PRODUCTION', 'RETIRED'));

CREATE TABLE questionbank.question_packs (
  workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE RESTRICT,
  id UUID NOT NULL,
  draft JSONB NOT NULL CHECK (jsonb_typeof(draft) = 'object'),
  updated_at TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (workspace_id, id)
);

CREATE INDEX question_packs_recent ON questionbank.question_packs (workspace_id, updated_at DESC, id DESC);

CREATE TABLE questionbank.question_pack_items (
  workspace_id UUID NOT NULL,
  pack_id UUID NOT NULL,
  question_id UUID NOT NULL,
  question_version INTEGER NOT NULL CHECK (question_version > 0),
  PRIMARY KEY (workspace_id, pack_id, question_id),
  FOREIGN KEY (workspace_id, pack_id) REFERENCES questionbank.question_packs ON DELETE RESTRICT,
  FOREIGN KEY (workspace_id, question_id, question_version)
    REFERENCES questionbank.question_revisions ON DELETE RESTRICT
);

CREATE INDEX question_pack_item_revision
  ON questionbank.question_pack_items (workspace_id, question_id, question_version);

CREATE TABLE questionbank.question_pack_audit (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  workspace_id UUID NOT NULL,
  pack_id UUID NOT NULL,
  actor_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
  occurred_at TIMESTAMPTZ NOT NULL,
  action VARCHAR(24) NOT NULL CHECK (action IN
    ('DRAFT_CREATED', 'DRAFT_UPDATED', 'ITEM_ADDED', 'ITEM_REMOVED', 'DECLARATION_UPDATED')),
  draft_revision INTEGER CHECK (draft_revision > 0),
  question_id UUID,
  question_version INTEGER CHECK (question_version > 0),
  rights_basis VARCHAR(32) CHECK (rights_basis IN
    ('PLATFORM_AUTHORED', 'LICENSED_FROM_THIRD_PARTY', 'PUBLIC_DOMAIN', 'CONTRIBUTOR_AGREEMENT')),
  evidence_reference VARCHAR(1000) CHECK (length(btrim(evidence_reference)) > 0),
  CHECK (
    (action IN ('DRAFT_CREATED', 'DRAFT_UPDATED') AND draft_revision IS NOT NULL
      AND question_id IS NULL AND question_version IS NULL AND rights_basis IS NULL
      AND evidence_reference IS NULL)
    OR (action IN ('ITEM_ADDED', 'ITEM_REMOVED', 'DECLARATION_UPDATED') AND draft_revision IS NULL
      AND question_id IS NOT NULL AND question_version IS NOT NULL AND rights_basis IS NOT NULL
      AND evidence_reference IS NOT NULL)
  ),
  FOREIGN KEY (workspace_id, pack_id) REFERENCES questionbank.question_packs ON DELETE RESTRICT
);

CREATE INDEX question_pack_audit_recent ON questionbank.question_pack_audit (workspace_id, pack_id, occurred_at DESC);

CREATE TABLE questionbank.question_pack_versions (
  workspace_id UUID NOT NULL,
  pack_id UUID NOT NULL,
  pack_version INTEGER NOT NULL CHECK (pack_version > 0),
  published_at TIMESTAMPTZ NOT NULL,
  snapshot JSONB NOT NULL CHECK (jsonb_typeof(snapshot) = 'object'),
  PRIMARY KEY (workspace_id, pack_id, pack_version),
  FOREIGN KEY (workspace_id, pack_id) REFERENCES questionbank.question_packs ON DELETE RESTRICT
);

CREATE FUNCTION questionbank.reject_question_pack_history_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'Question pack history is immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER question_pack_audit_append_only BEFORE UPDATE OR DELETE ON questionbank.question_pack_audit
  FOR EACH ROW EXECUTE FUNCTION questionbank.reject_question_pack_history_mutation();
CREATE TRIGGER question_pack_versions_append_only BEFORE UPDATE OR DELETE ON questionbank.question_pack_versions
  FOR EACH ROW EXECUTE FUNCTION questionbank.reject_question_pack_history_mutation();
