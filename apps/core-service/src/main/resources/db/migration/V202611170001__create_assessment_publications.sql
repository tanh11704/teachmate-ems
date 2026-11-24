CREATE TABLE assessment.assessment_publications (
 id UUID PRIMARY KEY,
 workspace_id UUID NOT NULL,
 assessment_id UUID NOT NULL,
 revision_number INT NOT NULL CHECK (revision_number > 0),
 policy_version INT NOT NULL CHECK (policy_version > 0),
 items_version INT NOT NULL CHECK (items_version > 0),
 blueprint_version INT CHECK (blueprint_version > 0),
 blueprint_generation_id UUID,
 title VARCHAR(160) NOT NULL,
 type VARCHAR(16) NOT NULL CHECK (type IN ('QUIZ','HOMEWORK','DIAGNOSTIC','MOCK','DRILL')),
 item_count INT NOT NULL CHECK (item_count BETWEEN 1 AND 200),
 total_points NUMERIC(8,2) NOT NULL CHECK (total_points > 0),
 warnings JSONB NOT NULL DEFAULT '[]',
 published_by UUID NOT NULL REFERENCES identity.accounts(id) ON DELETE RESTRICT,
 published_at TIMESTAMPTZ NOT NULL,
 UNIQUE (workspace_id,id),
 UNIQUE (workspace_id,assessment_id,revision_number),
 UNIQUE (workspace_id,assessment_id,policy_version,items_version),
 FOREIGN KEY (workspace_id,assessment_id) REFERENCES assessment.assessments(workspace_id,id) ON DELETE RESTRICT,
 FOREIGN KEY (workspace_id,assessment_id,policy_version) REFERENCES assessment.policy_snapshots(workspace_id,assessment_id,version) ON DELETE RESTRICT
);
CREATE TABLE assessment.assessment_publication_items (
 workspace_id UUID NOT NULL,
 publication_id UUID NOT NULL,
 position INT NOT NULL CHECK (position BETWEEN 1 AND 200),
 question_id UUID NOT NULL,
 question_version INT NOT NULL CHECK (question_version > 0),
 points NUMERIC(6,2) NOT NULL CHECK (points > 0 AND points <= 100),
 PRIMARY KEY (workspace_id,publication_id,position),
 UNIQUE (workspace_id,publication_id,question_id),
 FOREIGN KEY (workspace_id,publication_id) REFERENCES assessment.assessment_publications(workspace_id,id) ON DELETE RESTRICT
);
CREATE INDEX assessment_publication_history ON assessment.assessment_publications(workspace_id,assessment_id,revision_number DESC);
CREATE FUNCTION assessment.reject_publication_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Assessment publications are immutable'; END;
$$;
CREATE TRIGGER immutable_assessment_publications BEFORE UPDATE OR DELETE ON assessment.assessment_publications
FOR EACH ROW EXECUTE FUNCTION assessment.reject_publication_mutation();
CREATE TRIGGER immutable_assessment_publication_items BEFORE UPDATE OR DELETE ON assessment.assessment_publication_items
FOR EACH ROW EXECUTE FUNCTION assessment.reject_publication_mutation();
