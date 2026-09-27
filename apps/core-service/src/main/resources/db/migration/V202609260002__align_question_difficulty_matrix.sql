ALTER TABLE questionbank.questions
    DROP CONSTRAINT questions_difficulty_check;

ALTER TABLE questionbank.questions
    ALTER COLUMN difficulty TYPE VARCHAR(24);

UPDATE questionbank.questions
SET difficulty = CASE difficulty
    WHEN 'EASY' THEN 'RECOGNITION'
    WHEN 'MEDIUM' THEN 'COMPREHENSION'
    WHEN 'HARD' THEN 'ADVANCED_APPLICATION'
    ELSE difficulty
END;

ALTER TABLE questionbank.questions
    ADD CONSTRAINT questions_difficulty_check
    CHECK (
        difficulty IN ('RECOGNITION', 'COMPREHENSION', 'APPLICATION', 'ADVANCED_APPLICATION')
    );
