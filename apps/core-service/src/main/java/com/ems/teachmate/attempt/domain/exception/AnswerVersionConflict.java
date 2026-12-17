package com.ems.teachmate.attempt.domain.exception;

import com.ems.teachmate.attempt.domain.model.AttemptAnswer;

public final class AnswerVersionConflict extends AttemptException {
  private final AttemptAnswer current;

  public AnswerVersionConflict(AttemptAnswer current) {
    super(AttemptError.ANSWER_VERSION_CONFLICT);
    this.current = current;
  }

  public AttemptAnswer current() {
    return current;
  }
}
