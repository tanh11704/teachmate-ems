CREATE TABLE curriculum.taxonomy_release_prerequisites (
    release_id UUID NOT NULL,
    concept_id UUID NOT NULL,
    prerequisite_id UUID NOT NULL,
    PRIMARY KEY (release_id, concept_id, prerequisite_id),
    CONSTRAINT fk_taxonomy_prerequisites_concept
        FOREIGN KEY (release_id, concept_id)
        REFERENCES curriculum.taxonomy_release_nodes(release_id, node_id) ON DELETE RESTRICT,
    CONSTRAINT fk_taxonomy_prerequisites_prerequisite
        FOREIGN KEY (release_id, prerequisite_id)
        REFERENCES curriculum.taxonomy_release_nodes(release_id, node_id) ON DELETE RESTRICT,
    CONSTRAINT ck_taxonomy_prerequisites_self CHECK (concept_id <> prerequisite_id)
);

CREATE INDEX idx_taxonomy_prerequisites_reverse
    ON curriculum.taxonomy_release_prerequisites(release_id, prerequisite_id);

CREATE TRIGGER taxonomy_release_prerequisites_append_only
    BEFORE UPDATE OR DELETE ON curriculum.taxonomy_release_prerequisites
    FOR EACH ROW EXECUTE FUNCTION curriculum.reject_taxonomy_release_mutation();

COMMENT ON TABLE curriculum.taxonomy_release_prerequisites IS
    'Directed prerequisite snapshots reference nodes from the same release only. Preexisting releases are not backfilled.';
