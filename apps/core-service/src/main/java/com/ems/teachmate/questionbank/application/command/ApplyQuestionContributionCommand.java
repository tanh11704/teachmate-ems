package com.ems.teachmate.questionbank.application.command;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ApplyQuestionContributionCommand(
    UUID attemptId,
    UUID questionId,
    long eventVersion,
    boolean eligible,
    boolean correct,
    BigDecimal score,
    BigDecimal maxScore,
    Instant occurredAt,
    UUID workspaceId) {
  public ApplyQuestionContributionCommand(
      UUID attemptId,
      UUID questionId,
      long eventVersion,
      boolean eligible,
      boolean correct,
      BigDecimal score,
      BigDecimal maxScore,
      Instant occurredAt) {
    this(attemptId, questionId, eventVersion, eligible, correct, score, maxScore, occurredAt, null);
  }

  public ApplyQuestionContributionCommand {
    if (eventVersion < 1) throw new IllegalArgumentException("Phiên bản event phải lớn hơn 0.");
    if (score != null && (maxScore == null || score.signum() < 0 || score.compareTo(maxScore) > 0))
      throw new IllegalArgumentException("Điểm thành phần không hợp lệ.");
  }
}
