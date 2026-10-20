CREATE TABLE questionbank.question_revisions (
 workspace_id UUID NOT NULL,
 question_id UUID NOT NULL REFERENCES questionbank.questions(id) ON DELETE RESTRICT,
 version INTEGER NOT NULL CHECK(version > 0),
 snapshot JSONB NOT NULL,
 PRIMARY KEY(workspace_id,question_id,version),
 CHECK (snapshot->>'id' = question_id::text),
 CHECK ((snapshot->>'version')::integer = version),
 CHECK (snapshot->>'workspaceId' = workspace_id::text)
);
INSERT INTO questionbank.question_revisions
SELECT q.workspace_id,q.id,q.version,jsonb_build_object('id',q.id,'workspaceId',q.workspace_id,'authorId',q.author_id,'content',q.content,'type',q.question_type,'answerItems',COALESCE((SELECT jsonb_agg(jsonb_build_object('itemKey',item_key,'content',content,'correct',is_correct) ORDER BY sort_order) FROM questionbank.question_answer_items WHERE question_id=q.id),'[]'::jsonb),'shortAnswer',q.short_answer,'shortAnswerMaxLength',q.short_answer_max_length,'gradingGuide',q.grading_guide,'subject',q.subject,'expectedTimeSeconds',q.expected_time_seconds,'cognitiveLevel',q.cognitive_level,'lifecycle',q.lifecycle,'visibility',q.visibility,'source',q.source,'sourceDocument',q.source_document,'sourceVersion',q.source_version,'sourceExam',q.source_exam,'importBatch',q.import_batch,'sourcePage',q.source_page,'version',q.version,'concepts',COALESCE((SELECT jsonb_agg(concept ORDER BY concept) FROM questionbank.question_concepts WHERE question_id=q.id),'[]'::jsonb),'createdAt',q.created_at,'updatedAt',q.updated_at) FROM questionbank.questions q;
CREATE TABLE questionbank.question_publications (
 workspace_id UUID NOT NULL,
 assessment_id UUID NOT NULL,
 question_id UUID NOT NULL,
 version INTEGER NOT NULL,
 PRIMARY KEY(workspace_id,assessment_id,question_id),
 UNIQUE(workspace_id,assessment_id,question_id,version),
 FOREIGN KEY(workspace_id,question_id,version) REFERENCES questionbank.question_revisions ON DELETE RESTRICT
);
CREATE TABLE questionbank.question_attempt_usage (
 workspace_id UUID NOT NULL,
 assessment_id UUID NOT NULL,
 attempt_id UUID NOT NULL,
 question_id UUID NOT NULL,
 version INTEGER NOT NULL,
 PRIMARY KEY(workspace_id,attempt_id,question_id),
 FOREIGN KEY(workspace_id,assessment_id,question_id,version) REFERENCES questionbank.question_publications(workspace_id,assessment_id,question_id,version) ON DELETE RESTRICT
);
CREATE FUNCTION questionbank.reject_snapshot_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 RAISE EXCEPTION 'Question history is immutable' USING ERRCODE='23514';
END;
$$;
CREATE TRIGGER immutable_question_revision BEFORE UPDATE OR DELETE ON questionbank.question_revisions
FOR EACH ROW EXECUTE FUNCTION questionbank.reject_snapshot_mutation();
CREATE TRIGGER immutable_question_publication BEFORE UPDATE OR DELETE ON questionbank.question_publications
FOR EACH ROW EXECUTE FUNCTION questionbank.reject_snapshot_mutation();
CREATE TRIGGER immutable_question_attempt_usage BEFORE UPDATE OR DELETE ON questionbank.question_attempt_usage
FOR EACH ROW EXECUTE FUNCTION questionbank.reject_snapshot_mutation();

CREATE FUNCTION questionbank.require_ready_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM questionbank.question_revisions r
   WHERE r.workspace_id=NEW.workspace_id AND r.question_id=NEW.question_id AND r.version=NEW.version
   AND r.snapshot->>'lifecycle'='READY') THEN
   RAISE EXCEPTION 'Only Ready revisions may be published' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END;
$$;
CREATE TRIGGER ready_question_publication BEFORE INSERT ON questionbank.question_publications
FOR EACH ROW EXECUTE FUNCTION questionbank.require_ready_revision();
