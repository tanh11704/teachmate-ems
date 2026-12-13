package com.ems.teachmate.assessment.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One immutable scoring revision. Question revisions are identified by (questionId,
 * questionVersion).
 */
public record FinalizedItemResponse(
    UUID attemptId,
    UUID questionId,
    int questionVersion,
    String optionId,
    Map<String, Boolean> statements,
    boolean isCorrect,
    BigDecimal score,
    BigDecimal maxScore,
    boolean eligible,
    Instant finalizedAt,
    long scoreVersion) {
  public FinalizedItemResponse {
    Objects.requireNonNull(attemptId);
    Objects.requireNonNull(questionId);
    Objects.requireNonNull(finalizedAt);
    statements = Map.copyOf(statements);
    if (questionVersion < 1 || scoreVersion < 1) {
      throw new IllegalArgumentException("Phiên bản câu hỏi hoặc phiên bản điểm không hợp lệ.");
    }
  }

  public boolean hasValidScore() {
    return score != null
        && maxScore != null
        && maxScore.signum() > 0
        && score.signum() >= 0
        && score.compareTo(maxScore) <= 0;
  }
}
