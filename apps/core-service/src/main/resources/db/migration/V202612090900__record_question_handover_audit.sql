ALTER TABLE questionbank.question_audit
    DROP CONSTRAINT question_audit_action_check,
    ALTER COLUMN action TYPE VARCHAR(24),
    ADD CONSTRAINT question_audit_action_check
        CHECK (action IN ('CREATED', 'UPDATED', 'TRANSITIONED', 'OWNERSHIP_TRANSFERRED')),
    ADD COLUMN previous_author_id UUID,
    ADD COLUMN new_author_id UUID,
    ADD COLUMN reason VARCHAR(500),
    ADD COLUMN author_membership_state VARCHAR(24),
    ADD CONSTRAINT question_audit_handover_check CHECK (
        (author_membership_state IS NULL AND reason IS NULL AND previous_author_id IS NULL
            AND new_author_id IS NULL AND action <> 'OWNERSHIP_TRANSFERRED')
        OR (author_membership_state IS NOT NULL AND author_membership_state = 'NO_ACTIVE_MEMBERSHIP'
            AND visibility = 'ORGANIZATION' AND reason IS NOT NULL AND char_length(btrim(reason)) > 0
            AND ((action = 'OWNERSHIP_TRANSFERRED' AND previous_author_id IS NOT NULL
                AND new_author_id IS NOT NULL AND previous_author_id <> new_author_id)
                OR (action = 'TRANSITIONED' AND from_lifecycle = 'APPROVED' AND to_lifecycle = 'ARCHIVED'
                    AND previous_author_id IS NULL AND new_author_id IS NULL)))
    );

CREATE FUNCTION questionbank.protect_question_handover_audit() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' AND NOT EXISTS (
        SELECT 1 FROM questionbank.questions q WHERE q.id = OLD.question_id
            AND q.workspace_id = OLD.workspace_id
    ) THEN
        RETURN OLD;
    END IF;
    RAISE EXCEPTION 'Question handover history is immutable' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER immutable_question_handover_audit
    BEFORE UPDATE OR DELETE ON questionbank.question_audit
    FOR EACH ROW WHEN (OLD.author_membership_state IS NOT NULL)
    EXECUTE FUNCTION questionbank.protect_question_handover_audit();
