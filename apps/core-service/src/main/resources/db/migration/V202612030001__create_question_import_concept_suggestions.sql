CREATE TABLE questionbank.question_import_concept_suggestions (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES organization.workspaces(id) ON DELETE CASCADE,
    import_id UUID NOT NULL REFERENCES questionbank.question_imports(id) ON DELETE CASCADE,
    candidate_index INTEGER NOT NULL CHECK (candidate_index >= 0),
    concept_id UUID NOT NULL,
    curriculum_subject_id UUID,
    origin VARCHAR(16) NOT NULL CHECK (origin IN ('AI', 'TEACHER')),
    confidence NUMERIC(4,3) CHECK (confidence BETWEEN 0 AND 1),
    model_version VARCHAR(120),
    status VARCHAR(16) NOT NULL CHECK (status IN ('SUGGESTED', 'CONFIRMED', 'REJECTED', 'SUPERSEDED')),
    is_primary BOOLEAN NOT NULL DEFAULT false,
    reviewed_by UUID REFERENCES identity.accounts(id) ON DELETE RESTRICT,
    reviewed_at TIMESTAMPTZ,
    review_mode VARCHAR(8) CHECK (review_mode IN ('BULK', 'SINGLE')),
    created_at TIMESTAMPTZ NOT NULL,
    CHECK (origin <> 'AI' OR (confidence IS NOT NULL AND model_version IS NOT NULL)),
    CHECK ((status IN ('CONFIRMED', 'REJECTED')) = (reviewed_by IS NOT NULL)),
    CHECK ((status IN ('CONFIRMED', 'REJECTED')) = (reviewed_at IS NOT NULL)),
    CHECK ((status IN ('CONFIRMED', 'REJECTED')) = (review_mode IS NOT NULL)),
    CHECK (NOT is_primary OR status = 'CONFIRMED')
);

CREATE UNIQUE INDEX question_import_concept_suggestions_active
    ON questionbank.question_import_concept_suggestions (import_id, candidate_index, concept_id)
    WHERE status IN ('SUGGESTED', 'CONFIRMED');

CREATE INDEX question_import_concept_suggestions_queue
    ON questionbank.question_import_concept_suggestions (workspace_id, import_id, candidate_index);

CREATE INDEX question_import_concept_suggestions_import
    ON questionbank.question_import_concept_suggestions (import_id);

CREATE FUNCTION questionbank.reject_concept_suggestion_provenance_mutation()
    RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Question import concept suggestion provenance is immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER question_import_concept_suggestions_immutable_provenance
    BEFORE UPDATE OF id, workspace_id, import_id, candidate_index, concept_id,
        curriculum_subject_id, origin, confidence, model_version, created_at
    ON questionbank.question_import_concept_suggestions
    FOR EACH ROW EXECUTE FUNCTION questionbank.reject_concept_suggestion_provenance_mutation();

COMMENT ON TABLE questionbank.question_import_concept_suggestions IS
    'Scored suggestions and teacher decisions for stable DOCX import candidate indexes; concept IDs have no curriculum FK';
