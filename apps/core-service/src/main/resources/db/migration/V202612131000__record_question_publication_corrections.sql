CREATE TABLE questionbank.question_publication_corrections (
    workspace_id UUID NOT NULL,
    publication_id UUID NOT NULL,
    question_id UUID NOT NULL,
    from_version INT NOT NULL,
    to_version INT NOT NULL CHECK (to_version > from_version),
    reason TEXT NOT NULL CHECK (char_length(reason) BETWEEN 1 AND 500 AND reason = btrim(reason)),
    corrected_by UUID NOT NULL,
    corrected_at TIMESTAMPTZ NOT NULL,
    correlation_id TEXT NOT NULL,
    PRIMARY KEY (workspace_id, publication_id, question_id, to_version),
    FOREIGN KEY (workspace_id, publication_id, question_id, from_version)
        REFERENCES questionbank.question_publications(workspace_id, assessment_id, question_id, version)
        ON DELETE RESTRICT,
    FOREIGN KEY (workspace_id, question_id, to_version)
        REFERENCES questionbank.question_revisions(workspace_id, question_id, version)
        ON DELETE RESTRICT
);

-- Latest corrections can use a backward scan of the primary key index.
CREATE TRIGGER immutable_question_publication_correction
BEFORE UPDATE OR DELETE ON questionbank.question_publication_corrections
FOR EACH ROW EXECUTE FUNCTION questionbank.reject_snapshot_mutation();
