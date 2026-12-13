CREATE TABLE curriculum.concept_platform_prerequisites (
    workspace_id UUID NOT NULL,
    subject_id UUID NOT NULL,
    concept_id UUID NOT NULL,
    platform_concept_id UUID NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_concept_platform_prerequisites PRIMARY KEY (concept_id, platform_concept_id),
    CONSTRAINT fk_platform_prerequisites_workspace FOREIGN KEY (workspace_id)
        REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    CONSTRAINT fk_platform_prerequisites_subject FOREIGN KEY (subject_id)
        REFERENCES curriculum.subjects(id) ON DELETE CASCADE,
    CONSTRAINT fk_platform_prerequisites_dependent FOREIGN KEY (concept_id, workspace_id, subject_id)
        REFERENCES curriculum.concepts(id, workspace_id, subject_id) ON DELETE NO ACTION,
    CONSTRAINT fk_platform_prerequisites_platform_concept FOREIGN KEY (platform_concept_id)
        REFERENCES curriculum.concepts(id) ON DELETE NO ACTION,
    CONSTRAINT fk_platform_prerequisites_actor FOREIGN KEY (created_by)
        REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    CONSTRAINT chk_platform_prerequisites_teacher_workspace
        CHECK (workspace_id <> '00000000-0000-4000-8000-000000000001')
);

CREATE INDEX idx_platform_prerequisites_platform_concept
    ON curriculum.concept_platform_prerequisites(platform_concept_id);
CREATE INDEX idx_platform_prerequisites_workspace_concept
    ON curriculum.concept_platform_prerequisites(workspace_id, concept_id);

COMMENT ON TABLE curriculum.concept_platform_prerequisites IS
    'Edges from platform concepts to workspace concepts. Platform concepts never depend on workspace concepts, so these edges cannot form cycles.';
COMMENT ON COLUMN curriculum.concept_platform_prerequisites.platform_concept_id IS
    'Platform prerequisite identity retained when hidden from the latest taxonomy release';
COMMENT ON COLUMN curriculum.concept_platform_prerequisites.concept_id IS
    'Dependent concept in the authoring workspace';
