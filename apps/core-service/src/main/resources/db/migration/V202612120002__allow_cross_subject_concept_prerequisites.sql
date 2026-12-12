ALTER TABLE curriculum.concept_prerequisites ADD COLUMN prerequisite_subject_id UUID;
UPDATE curriculum.concept_prerequisites SET prerequisite_subject_id = subject_id;
ALTER TABLE curriculum.concept_prerequisites ALTER COLUMN prerequisite_subject_id SET NOT NULL;

ALTER TABLE curriculum.concept_prerequisites
    DROP CONSTRAINT fk_concept_prerequisites_prerequisite,
    ADD CONSTRAINT fk_concept_prerequisites_prerequisite
        FOREIGN KEY (prerequisite_id, workspace_id, prerequisite_subject_id)
        REFERENCES curriculum.concepts(id, workspace_id, subject_id) ON DELETE NO ACTION,
    ADD CONSTRAINT fk_concept_prerequisites_prerequisite_subject
        FOREIGN KEY (prerequisite_subject_id) REFERENCES curriculum.subjects(id) ON DELETE CASCADE;

DROP INDEX curriculum.idx_concept_prerequisites_dependents;
CREATE INDEX idx_concept_prerequisites_workspace_prerequisite
    ON curriculum.concept_prerequisites(workspace_id, prerequisite_id);
-- Upstream walks use the existing PK (concept_id, prerequisite_id): concept IDs are globally unique,
-- so its leading concept_id narrows the scan before the mandatory workspace filter is applied.
COMMENT ON TABLE curriculum.concept_prerequisites IS
    'Directed prerequisite edges within a workspace, including across subjects; each side has a composite concept FK';
COMMENT ON COLUMN curriculum.concept_prerequisites.subject_id IS
    'Subject of concept_id (the dependent)';
COMMENT ON COLUMN curriculum.concept_prerequisites.prerequisite_subject_id IS
    'Subject of prerequisite_id; may differ from the dependent subject within the same workspace';
