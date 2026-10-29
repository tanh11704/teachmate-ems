CREATE TABLE classroom.invitations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    classroom_id UUID NOT NULL,
    student_id UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    accepted_at TIMESTAMPTZ,
    retired BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (workspace_id, classroom_id) REFERENCES classroom.classrooms(workspace_id, id) ON DELETE CASCADE,
    CHECK (expires_at = created_at + INTERVAL '168 hours'),
    CHECK (accepted_at IS NULL OR (accepted_at >= created_at AND accepted_at < expires_at)),
    CHECK (NOT retired OR accepted_at IS NULL)
);
-- Expired rows are retired under the classroom lock before reissuing a new invitation.
CREATE UNIQUE INDEX uq_classroom_pending_invitation
    ON classroom.invitations(workspace_id, classroom_id, student_id)
    WHERE accepted_at IS NULL AND NOT retired;
CREATE INDEX idx_classroom_invitation_inbox
    ON classroom.invitations(student_id, created_at DESC, id DESC)
    WHERE accepted_at IS NULL AND NOT retired;
