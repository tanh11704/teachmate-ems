CREATE TABLE classroom.collaborators (
 id UUID PRIMARY KEY,
 workspace_id UUID NOT NULL,
 classroom_id UUID NOT NULL,
 account_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 role VARCHAR(20) NOT NULL CHECK (role IN ('CO_TEACHER','ASSISTANT')),
 status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','ACTIVE','DECLINED','REVOKED','EXPIRED')),
 invited_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 invited_at TIMESTAMPTZ NOT NULL,
 expires_at TIMESTAMPTZ NOT NULL,
 responded_at TIMESTAMPTZ,
 revoked_at TIMESTAMPTZ,
 revoked_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 FOREIGN KEY (workspace_id,classroom_id) REFERENCES classroom.classrooms(workspace_id,id) ON DELETE CASCADE,
 CHECK (expires_at = invited_at + INTERVAL '168 hours'),
 CHECK (account_id <> invited_by),
 CHECK ((status='REVOKED') = (revoked_at IS NOT NULL)),
 CHECK ((revoked_at IS NULL) = (revoked_by IS NULL)),
 CHECK (responded_at IS NULL OR responded_at < expires_at OR status IN ('REVOKED','EXPIRED'))
);
CREATE UNIQUE INDEX uq_classroom_live_collaborator ON classroom.collaborators(workspace_id,classroom_id,account_id) WHERE status IN ('PENDING','ACTIVE');
CREATE INDEX idx_classroom_collaborator_access ON classroom.collaborators(workspace_id,account_id,classroom_id) WHERE status='ACTIVE';
CREATE INDEX idx_classroom_collaborator_inbox ON classroom.collaborators(workspace_id,account_id,invited_at DESC,id DESC) WHERE status='PENDING';
