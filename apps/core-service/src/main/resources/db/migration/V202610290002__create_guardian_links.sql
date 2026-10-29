CREATE SCHEMA guardian;
CREATE TABLE guardian.link_invitations (
 id UUID PRIMARY KEY,
 student_account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE CASCADE,
 parent_email VARCHAR(254) NOT NULL,
 initiator_type VARCHAR(16) NOT NULL CHECK (initiator_type IN ('STUDENT','SCHOOL')),
 initiated_by UUID NOT NULL REFERENCES identity.accounts(id),
 source_workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
 source_classroom_id UUID,
 token_hash VARCHAR(64) UNIQUE NOT NULL,
 code_hash VARCHAR(64) UNIQUE NOT NULL,
 status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING','ACCEPTED','REVOKED')),
 expires_at TIMESTAMPTZ NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 accepted_at TIMESTAMPTZ,
 accepted_by UUID REFERENCES identity.accounts(id),
 revoked_at TIMESTAMPTZ
);
CREATE INDEX ix_guardian_invitations_student ON guardian.link_invitations(student_account_id,created_at DESC);
CREATE INDEX ix_guardian_invitations_workspace ON guardian.link_invitations(source_workspace_id,created_at DESC);
CREATE INDEX ix_guardian_invitations_pending ON guardian.link_invitations(student_account_id,parent_email) WHERE status='PENDING';
COMMENT ON TABLE guardian.link_invitations IS 'Email-bound invitations; secrets are only sent by SMTP and stored as SHA-256 hashes.';
CREATE TABLE guardian.links (
 id UUID PRIMARY KEY,
 parent_account_id UUID NOT NULL REFERENCES identity.accounts(id),
 student_account_id UUID NOT NULL REFERENCES identity.accounts(id),
 invitation_id UUID NOT NULL REFERENCES guardian.link_invitations(id),
 status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE','REVOKED')),
 linked_at TIMESTAMPTZ NOT NULL,
 revoked_at TIMESTAMPTZ,
 revoked_by UUID REFERENCES identity.accounts(id),
 revoke_reason VARCHAR(500),
 CHECK ((status='REVOKED') = (revoked_at IS NOT NULL)),
 CHECK (parent_account_id <> student_account_id)
);
CREATE UNIQUE INDEX ux_guardian_links_active ON guardian.links(parent_account_id,student_account_id) WHERE status='ACTIVE';
CREATE INDEX ix_guardian_links_student ON guardian.links(student_account_id,status);
CREATE INDEX ix_guardian_links_parent ON guardian.links(parent_account_id,linked_at DESC);
COMMENT ON TABLE guardian.links IS 'Account-scoped guardian relationship; revoked rows are retained, re-linking inserts a new row.';
INSERT INTO identity.permissions(code,name,description) VALUES
 ('GUARDIAN_LINK_REQUEST','Mời phụ huynh liên kết','Học sinh mời phụ huynh liên kết tài khoản'),
 ('GUARDIAN_LINK_SCHOOL_INVITE','Nhà trường mời phụ huynh','Gửi lời mời liên kết phụ huynh cho học sinh đang học');
INSERT INTO identity.role_permissions(role,permission_code) VALUES
 ('STUDENT','GUARDIAN_LINK_REQUEST'),
 ('ORG_OWNER','GUARDIAN_LINK_SCHOOL_INVITE'),
 ('ORG_MANAGER','GUARDIAN_LINK_SCHOOL_INVITE'),
 ('SYSTEM_ADMIN','GUARDIAN_LINK_REQUEST'),
 ('SYSTEM_ADMIN','GUARDIAN_LINK_SCHOOL_INVITE');

CREATE TABLE guardian.request_receipts (
 actor_account_id UUID NOT NULL REFERENCES identity.accounts(id),
 workspace_id UUID NOT NULL REFERENCES organization.workspaces(id),
 operation VARCHAR(32) NOT NULL,
 request_key VARCHAR(255) NOT NULL,
 response_json TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 PRIMARY KEY(actor_account_id,workspace_id,operation,request_key)
);
COMMENT ON TABLE guardian.request_receipts IS 'Scoped idempotency responses without invitation secrets; current access is rechecked on acceptance replay.';
