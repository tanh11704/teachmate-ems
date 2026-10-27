-- Independent tombstones survive the question/audit cascade and workspace/account removal.
CREATE TABLE questionbank.question_deletions (
 question_id UUID PRIMARY KEY,
 workspace_id UUID NOT NULL,
 actor_id UUID NOT NULL,
 deleted_at TIMESTAMPTZ NOT NULL,
 last_version INTEGER NOT NULL CHECK(last_version>0),
 correlation_id TEXT
);
CREATE INDEX idx_question_deletions_workspace_time
 ON questionbank.question_deletions(workspace_id,deleted_at DESC);
CREATE TRIGGER immutable_question_deletion BEFORE UPDATE OR DELETE ON questionbank.question_deletions
 FOR EACH ROW EXECUTE FUNCTION questionbank.reject_snapshot_mutation();
COMMENT ON TABLE questionbank.question_deletions IS
 'Minimal append-only deletion audit, independent of deleted question content; future retention/anonymization policy applies';

-- A future caller cannot bypass the history recorder by deleting directly through JPA/SQL.
CREATE FUNCTION questionbank.require_question_deletion_audit() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM questionbank.question_deletions d
   WHERE d.question_id=OLD.id AND d.workspace_id=OLD.workspace_id AND d.last_version=OLD.version) THEN
   RAISE EXCEPTION 'Question deletion audit is required' USING ERRCODE='23514';
 END IF;
 RETURN OLD;
END;
$$;
CREATE TRIGGER require_question_deletion_audit BEFORE DELETE ON questionbank.questions
 FOR EACH ROW EXECUTE FUNCTION questionbank.require_question_deletion_audit();
