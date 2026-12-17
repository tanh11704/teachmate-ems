package com.ems.teachmate.attempt.domain.model;

import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

public record ItemResult(
    int position,
    UUID questionId,
    int questionVersion,
    QuestionType type,
    AnswerValue rawAnswer,
    String normalizedAnswer,
    ItemOutcome outcome,
    BigDecimal score,
    BigDecimal maxScore,
    int keyVersion) {
  public ItemResult(
      int position,
      UUID questionId,
      int questionVersion,
      QuestionType type,
      AnswerValue rawAnswer,
      String normalizedAnswer,
      ItemOutcome outcome,
      BigDecimal score,
      BigDecimal maxScore) {
    this(
        position,
        questionId,
        questionVersion,
        type,
        rawAnswer,
        normalizedAnswer,
        outcome,
        score,
        maxScore,
        questionVersion);
  }

  public ItemResult {
    Objects.requireNonNull(questionId);
    Objects.requireNonNull(type);
    Objects.requireNonNull(outcome);
    if (position < 1
        || questionVersion < 1
        || keyVersion < questionVersion
        || maxScore == null
        || maxScore.signum() <= 0
        || maxScore.scale() > 2
        || (outcome == ItemOutcome.PENDING_MANUAL_REVIEW) != (score == null)
        || (score != null
            && (score.signum() < 0 || score.scale() > 2 || score.compareTo(maxScore) > 0))) {
      throw new IllegalArgumentException("Invalid item result");
    }
  }
}
