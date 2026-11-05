-- Only whole unpublished questions may be deleted; individual revisions remain append-only.
ALTER TABLE questionbank.question_revisions DROP CONSTRAINT question_revisions_question_id_fkey;
ALTER TABLE questionbank.question_revisions ADD CONSTRAINT question_revisions_question_id_fkey
  FOREIGN KEY(question_id) REFERENCES questionbank.questions(id) ON DELETE CASCADE;

CREATE FUNCTION questionbank.protect_published_question() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF EXISTS (SELECT 1 FROM questionbank.question_publications
   WHERE workspace_id=OLD.workspace_id AND question_id=OLD.id) THEN
   RAISE EXCEPTION 'Published questions must be archived' USING ERRCODE='23514';
 END IF;
 IF EXISTS (SELECT 1 FROM questionbank.question_statistic_contributions WHERE question_id=OLD.id) THEN
   RAISE EXCEPTION 'Attempt history must be retained' USING ERRCODE='23514';
 END IF;
 RETURN OLD;
END;
$$;
CREATE TRIGGER protect_published_question BEFORE DELETE ON questionbank.questions
FOR EACH ROW EXECUTE FUNCTION questionbank.protect_published_question();

CREATE FUNCTION questionbank.protect_question_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='DELETE' AND NOT EXISTS (SELECT 1 FROM questionbank.questions WHERE id=OLD.question_id)
   AND NOT EXISTS (SELECT 1 FROM questionbank.question_publications
     WHERE workspace_id=OLD.workspace_id AND question_id=OLD.question_id) THEN
   RETURN OLD;
 END IF;
 RAISE EXCEPTION 'Question history is immutable' USING ERRCODE='23514';
END;
$$;
DROP TRIGGER immutable_question_revision ON questionbank.question_revisions;
CREATE TRIGGER immutable_question_revision BEFORE UPDATE OR DELETE ON questionbank.question_revisions
FOR EACH ROW EXECUTE FUNCTION questionbank.protect_question_revision();

ALTER TABLE questionbank.question_attempt_usage ADD COLUMN recorded_at TIMESTAMPTZ NOT NULL DEFAULT now();
COMMENT ON COLUMN questionbank.question_attempt_usage.recorded_at IS
  'First recording time; pre-migration rows receive migration time, not reconstructed attempt time';
CREATE INDEX idx_question_usage_revision ON questionbank.question_attempt_usage
  (workspace_id,question_id,version,recorded_at DESC,attempt_id DESC);
CREATE INDEX idx_question_publications_question ON questionbank.question_publications(workspace_id,question_id);

-- Legacy contributions may predate publication/version tracking; never infer or erase their history.
ALTER TABLE questionbank.question_statistic_contributions
  DROP CONSTRAINT question_statistic_contributions_question_id_fkey;
ALTER TABLE questionbank.question_statistic_contributions
  ADD CONSTRAINT question_statistic_contributions_question_id_fkey
  FOREIGN KEY(question_id) REFERENCES questionbank.questions(id) ON DELETE RESTRICT;
