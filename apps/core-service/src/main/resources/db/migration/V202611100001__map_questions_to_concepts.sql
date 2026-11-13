-- The concept FK uses NO ACTION (not CASCADE): a mapped concept can be archived but not deleted,
-- while deleting a workspace still removes its questions and concepts in one statement.
CREATE TABLE questionbank.question_concept_mappings (
    question_id UUID NOT NULL,
    concept_id UUID NOT NULL,
    is_primary BOOLEAN NOT NULL DEFAULT false,
    CONSTRAINT pk_question_concept_mappings PRIMARY KEY (question_id, concept_id),
    CONSTRAINT fk_question_concept_mappings_question FOREIGN KEY (question_id)
        REFERENCES questionbank.questions(id) ON DELETE CASCADE,
    CONSTRAINT fk_question_concept_mappings_concept FOREIGN KEY (concept_id)
        REFERENCES curriculum.concepts(id) ON DELETE NO ACTION
);

CREATE UNIQUE INDEX uq_question_concept_mappings_primary
    ON questionbank.question_concept_mappings(question_id) WHERE is_primary;
CREATE INDEX idx_question_concept_mappings_concept
    ON questionbank.question_concept_mappings(concept_id, question_id);

-- A free-form tag becomes a mapping only when it names exactly one concept the question could
-- select today: an ACTIVE concept of an ACTIVE subject in its own workspace, or a concept ACTIVE in
-- the latest platform release. Ambiguous and unmatched tags stay behind as legacy tags.
WITH selectable AS (
    SELECT c.id, c.workspace_id AS owner_id, lower(btrim(c.name)) AS label
    FROM curriculum.concepts c
    JOIN curriculum.subjects s ON s.id = c.subject_id
    WHERE c.status = 'ACTIVE' AND s.status = 'ACTIVE'
      AND c.workspace_id <> '00000000-0000-4000-8000-000000000001'
    UNION ALL
    SELECT n.node_id, NULL, lower(btrim(n.name))
    FROM curriculum.taxonomy_release_nodes n
    JOIN curriculum.taxonomy_releases r ON r.id = n.release_id
    WHERE r.version = (SELECT max(version) FROM curriculum.taxonomy_releases)
      AND n.node_type = 'CONCEPT' AND n.status = 'ACTIVE'
      AND EXISTS (SELECT 1 FROM curriculum.concepts d
                  WHERE d.id = n.node_id
                    AND d.workspace_id = '00000000-0000-4000-8000-000000000001')
),
matched AS (
    SELECT t.question_id, t.concept AS tag, (array_agg(s.id))[1] AS concept_id
    FROM questionbank.question_concepts t
    JOIN questionbank.questions q ON q.id = t.question_id
    JOIN selectable s
      ON s.label = lower(btrim(t.concept)) AND (s.owner_id IS NULL OR s.owner_id = q.workspace_id)
    GROUP BY t.question_id, t.concept
    HAVING count(*) = 1
),
mapped AS (
    INSERT INTO questionbank.question_concept_mappings (question_id, concept_id)
    SELECT DISTINCT question_id, concept_id FROM matched
)
DELETE FROM questionbank.question_concepts t
USING matched m
WHERE t.question_id = m.question_id AND t.concept = m.tag;

COMMENT ON TABLE questionbank.question_concept_mappings IS
    'Curriculum concepts a question assesses, by stable concept id; at most one is primary';
COMMENT ON TABLE questionbank.question_concepts IS
    'Legacy free-form tags that could not be matched to exactly one curriculum concept';
