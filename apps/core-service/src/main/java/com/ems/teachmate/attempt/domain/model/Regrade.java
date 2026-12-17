package com.ems.teachmate.attempt.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Regrade(
    UUID id,
    UUID assignmentId,
    UUID publicationId,
    UUID questionId,
    int fromVersion,
    int toVersion,
    String reason,
    UUID actorId,
    Instant createdAt,
    String correlationId,
    int affectedCount,
    int changedCount) {
  public record Change(
      UUID regradeId,
      UUID attemptId,
      UUID studentId,
      int previousScoreVersion,
      int scoreVersion,
      BigDecimal oldScore,
      BigDecimal newScore,
      ScoringStatus oldStatus,
      ScoringStatus newStatus) {}
}
