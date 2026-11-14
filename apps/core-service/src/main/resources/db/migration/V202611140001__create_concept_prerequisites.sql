CREATE UNIQUE INDEX uq_concepts_id_workspace_subject
    ON curriculum.concepts(id, workspace_id, subject_id);

CREATE TABLE curriculum.concept_prerequisites (
    workspace_id UUID NOT NULL,
    subject_id UUID NOT NULL,
    prerequisite_id UUID NOT NULL,
    concept_id UUID NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_concept_prerequisites PRIMARY KEY (concept_id, prerequisite_id),
    CONSTRAINT fk_concept_prerequisites_workspace FOREIGN KEY (workspace_id)
        REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    CONSTRAINT fk_concept_prerequisites_subject FOREIGN KEY (subject_id)
        REFERENCES curriculum.subjects(id) ON DELETE CASCADE,
    CONSTRAINT fk_concept_prerequisites_prerequisite
        FOREIGN KEY (prerequisite_id, workspace_id, subject_id)
        REFERENCES curriculum.concepts(id, workspace_id, subject_id) ON DELETE NO ACTION,
    CONSTRAINT fk_concept_prerequisites_concept
        FOREIGN KEY (concept_id, workspace_id, subject_id)
        REFERENCES curriculum.concepts(id, workspace_id, subject_id) ON DELETE NO ACTION,
    CONSTRAINT fk_concept_prerequisites_creator FOREIGN KEY (created_by)
        REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT ck_concept_prerequisites_self CHECK (prerequisite_id <> concept_id)
);
CREATE INDEX idx_concept_prerequisites_dependents
    ON curriculum.concept_prerequisites(subject_id, prerequisite_id);
COMMENT ON TABLE curriculum.concept_prerequisites IS
    'Directed prerequisite edges; composite foreign keys enforce the same workspace and subject';

ALTER TABLE curriculum.change_log
    ADD COLUMN related_node_id UUID,
    ADD COLUMN related_name VARCHAR(160),
    DROP CONSTRAINT ck_change_log_action,
    ADD CONSTRAINT ck_change_log_action CHECK (action IN (
        'CREATED', 'RENAMED', 'DESCRIPTION_CHANGED', 'MOVED', 'REORDERED',
        'ARCHIVED', 'RESTORED', 'DELETED', 'SUBJECT_UPDATED',
        'PREREQUISITE_ADDED', 'PREREQUISITE_REMOVED'));
COMMENT ON COLUMN curriculum.change_log.related_node_id IS
    'Related node snapshot without FK, preserved after node deletion';
COMMENT ON COLUMN curriculum.change_log.related_name IS
    'Related node name captured at the time of the edit';
