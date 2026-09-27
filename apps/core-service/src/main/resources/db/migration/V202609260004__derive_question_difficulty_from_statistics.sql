ALTER TABLE questionbank.questions
    DROP CONSTRAINT IF EXISTS questions_difficulty_check;

DROP INDEX IF EXISTS questionbank.idx_questions_workspace_difficulty;

ALTER TABLE questionbank.questions
    DROP COLUMN difficulty;

ALTER TABLE questionbank.questions
    DROP CONSTRAINT IF EXISTS questions_cognitive_level_check;

UPDATE questionbank.questions
SET cognitive_level = CASE cognitive_level
    WHEN 'REMEMBER' THEN 'NHAN_BIET'
    WHEN 'UNDERSTAND' THEN 'THONG_HIEU'
    WHEN 'APPLY' THEN 'VAN_DUNG'
    WHEN 'ANALYZE' THEN 'VAN_DUNG_CAO'
    WHEN 'EVALUATE' THEN 'VAN_DUNG_CAO'
    WHEN 'CREATE' THEN 'VAN_DUNG_CAO'
    ELSE cognitive_level
END;

ALTER TABLE questionbank.questions
    ALTER COLUMN cognitive_level TYPE VARCHAR(16),
    ADD CONSTRAINT questions_cognitive_level_check CHECK (
        cognitive_level IN ('NHAN_BIET', 'THONG_HIEU', 'VAN_DUNG', 'VAN_DUNG_CAO')
    );

CREATE TABLE questionbank.question_statistic_contributions (
    attempt_id UUID NOT NULL,
    question_id UUID NOT NULL REFERENCES questionbank.questions(id) ON DELETE CASCADE,
    eligible BOOLEAN NOT NULL,
    is_correct BOOLEAN NOT NULL,
    score NUMERIC(12, 4),
    max_score NUMERIC(12, 4),
    last_event_version BIGINT NOT NULL CHECK (last_event_version >= 1),
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (attempt_id, question_id),
    CHECK (score IS NULL OR score >= 0),
    CHECK (max_score IS NULL OR max_score > 0),
    CHECK (score IS NULL OR max_score IS NOT NULL),
    CHECK (score IS NULL OR score <= max_score)
);

CREATE TABLE questionbank.question_statistics (
    question_id UUID PRIMARY KEY REFERENCES questionbank.questions(id) ON DELETE CASCADE,
    sample_size BIGINT NOT NULL DEFAULT 0 CHECK (sample_size >= 0),
    correct_count BIGINT NOT NULL DEFAULT 0 CHECK (
        correct_count >= 0 AND correct_count <= sample_size
    ),
    correct_rate DOUBLE PRECISION NOT NULL DEFAULT 0 CHECK (
        correct_rate >= 0 AND correct_rate <= 1
    ),
    difficulty_index DOUBLE PRECISION NOT NULL DEFAULT 0 CHECK (
        difficulty_index >= 0 AND difficulty_index <= 1
    ),
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_question_statistic_contributions_question
    ON questionbank.question_statistic_contributions(question_id)
    WHERE eligible;

COMMENT ON TABLE questionbank.question_statistic_contributions IS
    'Idempotent source of truth keyed by attempt and question for empirical statistics';
COMMENT ON COLUMN questionbank.question_statistic_contributions.last_event_version IS
    'Monotonic version used to reject duplicate and out-of-order attempt result events';
COMMENT ON TABLE questionbank.question_statistics IS
    'Rebuildable aggregate derived from eligible finalized contributions';
