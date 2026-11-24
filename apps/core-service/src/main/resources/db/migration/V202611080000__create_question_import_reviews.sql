CREATE TABLE questionbank.question_imports (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    owner_id UUID NOT NULL REFERENCES identity.accounts(id),
    file_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    object_key VARCHAR(500) NOT NULL UNIQUE,
    request_key UUID NOT NULL,
    source_hash VARCHAR(64) NOT NULL,
    UNIQUE (workspace_id, owner_id, request_key),
    extractor_version VARCHAR(120) NOT NULL,
    candidates TEXT,
    status VARCHAR(24) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    manual_retries INTEGER NOT NULL DEFAULT 0,
    checkpoint JSONB NOT NULL DEFAULT '{}',
    error_code VARCHAR(64),
    lease_until TIMESTAMPTZ,
    page_count INTEGER,
    subject VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT question_import_status CHECK (status IN ('QUEUED','PROCESSING','REVIEW_REQUIRED','COMPLETED','FAILED')),
    CONSTRAINT question_import_attempts CHECK (attempts >= 0 AND manual_retries BETWEEN 0 AND 3)
);
CREATE INDEX idx_question_imports_owner ON questionbank.question_imports(workspace_id, owner_id, created_at DESC);
COMMENT ON TABLE questionbank.question_imports IS 'Untrusted extraction evidence and mandatory teacher verification outcomes; source binaries remain private in object storage';
CREATE INDEX idx_question_import_jobs ON questionbank.question_imports(status, lease_until);
CREATE INDEX idx_question_import_quota ON questionbank.question_imports(workspace_id, owner_id, status);
