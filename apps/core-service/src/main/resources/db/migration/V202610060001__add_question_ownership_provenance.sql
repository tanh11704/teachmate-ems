ALTER TABLE questionbank.questions
  ADD COLUMN visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE'
    CHECK (visibility IN ('PRIVATE', 'ORGANIZATION', 'PLATFORM', 'LICENSED')),
  ADD COLUMN source_document VARCHAR(500),
  ADD COLUMN source_version VARCHAR(200),
  ADD COLUMN source_exam VARCHAR(500),
  ADD COLUMN import_batch VARCHAR(200),
  ADD COLUMN source_page INTEGER CHECK (source_page > 0),
  ADD COLUMN version INTEGER NOT NULL DEFAULT 1 CHECK (version > 0);

CREATE TABLE questionbank.question_audit (
  id UUID PRIMARY KEY,
  question_id UUID NOT NULL REFERENCES questionbank.questions(id) ON DELETE CASCADE,
  workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
  actor_id UUID NOT NULL REFERENCES identity.accounts(id),
  action VARCHAR(16) NOT NULL CHECK (action IN ('CREATED', 'UPDATED')),
  version INTEGER NOT NULL CHECK (version > 0),
  visibility VARCHAR(16) NOT NULL CHECK (visibility IN ('PRIVATE', 'ORGANIZATION', 'PLATFORM', 'LICENSED')),
  source VARCHAR(500),
  source_document VARCHAR(500),
  source_version VARCHAR(200),
  source_exam VARCHAR(500),
  import_batch VARCHAR(200),
  source_page INTEGER CHECK (source_page > 0),
  occurred_at TIMESTAMPTZ NOT NULL,
  UNIQUE (question_id, version)
);

CREATE INDEX idx_question_audit_question_version
  ON questionbank.question_audit(workspace_id, question_id, version DESC);

-- Preserve the pre-migration provenance as the initial version, rather than inventing old edits.
INSERT INTO questionbank.question_audit
  (id, question_id, workspace_id, actor_id, action, version, visibility, source, occurred_at)
SELECT id, id, workspace_id, author_id, 'CREATED', 1, visibility, source, updated_at
FROM questionbank.questions;

CREATE INDEX idx_questions_workspace_visibility_author
  ON questionbank.questions(workspace_id, visibility, author_id);
