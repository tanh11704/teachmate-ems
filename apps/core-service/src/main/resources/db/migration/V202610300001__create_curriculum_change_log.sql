CREATE TABLE curriculum.change_log (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    subject_id UUID NOT NULL,
    node_type VARCHAR(16) NOT NULL,
    node_id UUID NOT NULL,
    action VARCHAR(24) NOT NULL,
    name_before VARCHAR(160),
    name_after VARCHAR(160),
    parent_before UUID,
    parent_after UUID,
    parent_name_before VARCHAR(160),
    parent_name_after VARCHAR(160),
    actor_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_change_log_workspace FOREIGN KEY (workspace_id)
        REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    CONSTRAINT fk_change_log_subject FOREIGN KEY (subject_id)
        REFERENCES curriculum.subjects(id) ON DELETE CASCADE,
    CONSTRAINT fk_change_log_actor FOREIGN KEY (actor_id)
        REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT ck_change_log_node_type
        CHECK (node_type IN ('SUBJECT', 'CHAPTER', 'LESSON', 'CONCEPT')),
    CONSTRAINT ck_change_log_action CHECK (action IN (
        'CREATED', 'RENAMED', 'DESCRIPTION_CHANGED', 'MOVED', 'REORDERED',
        'ARCHIVED', 'RESTORED', 'DELETED', 'SUBJECT_UPDATED'))
);

CREATE INDEX idx_change_log_subject_time
    ON curriculum.change_log(workspace_id, subject_id, occurred_at DESC, id DESC);
CREATE INDEX idx_change_log_node_time
    ON curriculum.change_log(workspace_id, node_id, occurred_at DESC, id DESC);

-- DELETE stays allowed so subject/workspace deletion can cascade.
CREATE FUNCTION curriculum.reject_change_log_update() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Curriculum change log is append-only';
END;
$$;
CREATE TRIGGER change_log_append_only BEFORE UPDATE ON curriculum.change_log
    FOR EACH ROW EXECUTE FUNCTION curriculum.reject_change_log_update();

COMMENT ON TABLE curriculum.change_log IS
    'Append-only history of curriculum edits; node and parent IDs have no FK because nodes may be deleted';
