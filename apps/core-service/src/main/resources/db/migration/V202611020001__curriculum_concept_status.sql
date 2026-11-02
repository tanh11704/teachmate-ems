ALTER TABLE curriculum.concepts
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    ADD CONSTRAINT ck_concepts_status CHECK (status IN ('ACTIVE', 'ARCHIVED'));

DROP INDEX curriculum.uq_concepts_topic_name;
CREATE UNIQUE INDEX uq_concepts_topic_name
    ON curriculum.concepts(topic_id, lower(name)) WHERE status = 'ACTIVE';

COMMENT ON COLUMN curriculum.concepts.status IS
    'ARCHIVED concepts retain their identity and references; editing requires restoring them';
