package com.ems.teachmate.attempt.domain.service;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.questionbank.domain.model.QuestionType;

public final class Regrader {
  private Regrader() {}

  public static ItemResult regrade(ItemResult old, AttemptItem pinned, GradingKey corrected) {
    if (old.type() == QuestionType.ESSAY)
      throw new AttemptException(AttemptError.REGRADE_TYPE_UNSUPPORTED);
    if (!old.questionId().equals(pinned.questionId())
        || old.questionVersion() != pinned.questionVersion()
        || old.type() != corrected.type())
      throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
    return AutoGrader.grade(pinned, corrected, old.rawAnswer());
  }
}
