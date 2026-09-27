ALTER TABLE questionbank.questions
  ADD COLUMN question_type VARCHAR(32),
  ADD COLUMN short_answer VARCHAR(4),
  ADD COLUMN short_answer_max_length SMALLINT,
  ADD COLUMN grading_guide TEXT;

UPDATE questionbank.questions
SET question_type = 'ESSAY',
    grading_guide = 'Cần bổ sung hướng dẫn chấm.'
WHERE question_type IS NULL;

ALTER TABLE questionbank.questions
  ALTER COLUMN question_type SET NOT NULL,
  ADD CONSTRAINT ck_question_type
    CHECK (question_type IN ('MULTIPLE_CHOICE', 'TRUE_FALSE', 'SHORT_ANSWER', 'ESSAY')),
  ADD CONSTRAINT ck_question_short_answer_length
    CHECK (
      (question_type = 'SHORT_ANSWER'
        AND short_answer IS NOT NULL
        AND short_answer_max_length = 4
        AND char_length(short_answer) <= 4)
      OR
      (question_type <> 'SHORT_ANSWER'
        AND short_answer IS NULL
        AND short_answer_max_length IS NULL)
    ),
  ADD CONSTRAINT ck_question_grading_guide
    CHECK (
      (question_type = 'ESSAY' AND grading_guide IS NOT NULL AND btrim(grading_guide) <> '')
      OR (question_type <> 'ESSAY' AND grading_guide IS NULL)
    );

CREATE TABLE questionbank.question_answer_items (
  question_id UUID NOT NULL REFERENCES questionbank.questions(id) ON DELETE CASCADE,
  sort_order INTEGER NOT NULL,
  item_key VARCHAR(1) NOT NULL,
  content TEXT NOT NULL,
  is_correct BOOLEAN NOT NULL,
  PRIMARY KEY (question_id, sort_order),
  CONSTRAINT uq_question_answer_item_key UNIQUE (question_id, item_key),
  CONSTRAINT ck_question_answer_item_key CHECK (item_key IN ('A', 'B', 'C', 'D')),
  CONSTRAINT ck_question_answer_content CHECK (btrim(content) <> '')
);
