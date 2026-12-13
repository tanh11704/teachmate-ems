package com.ems.teachmate.attempt.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record AttemptScore(
    UUID attemptId,
    int scoreVersion,
    String ruleset,
    ScoringStatus status,
    BigDecimal autoScore,
    BigDecimal maxScore,
    Instant scoredAt,
    Instant gradedAt,
    List<ItemResult> items) {
  public static final String AUTO_V1 = "AUTO_V1";

  public AttemptScore {
    Objects.requireNonNull(attemptId);
    Objects.requireNonNull(scoredAt);
    items = List.copyOf(items);
    if (scoreVersion < 1
        || ruleset == null
        || ruleset.isBlank()
        || status
            != (hasPending(items) ? ScoringStatus.PENDING_MANUAL_REVIEW : ScoringStatus.GRADED)
        || (status == ScoringStatus.GRADED) != (gradedAt != null)
        || autoScore == null
        || maxScore == null
        || autoScore.signum() < 0
        || maxScore.signum() < 0
        || autoScore.scale() > 2
        || maxScore.scale() > 2
        || autoScore.compareTo(maxScore) > 0) {
      throw new IllegalArgumentException("Invalid attempt score");
    }
  }

  public static AttemptScore of(
      UUID attemptId, int scoreVersion, Instant scoredAt, List<ItemResult> items) {
    return calculate(attemptId, scoreVersion, scoredAt, scoredAt, items);
  }

  public static AttemptScore regraded(AttemptScore previous, List<ItemResult> items, Instant now) {
    Instant gradedAt = previous.gradedAt() == null ? now : previous.gradedAt();
    return calculate(previous.attemptId(), previous.scoreVersion() + 1, now, gradedAt, items);
  }

  private static AttemptScore calculate(
      UUID attemptId,
      int scoreVersion,
      Instant scoredAt,
      Instant gradedAt,
      List<ItemResult> items) {
    BigDecimal autoScore = BigDecimal.ZERO;
    BigDecimal maxScore = BigDecimal.ZERO;
    for (ItemResult item : items) {
      if (item.score() != null) autoScore = autoScore.add(item.score());
      maxScore = maxScore.add(item.maxScore());
    }
    boolean pending = hasPending(items);
    return new AttemptScore(
        attemptId,
        scoreVersion,
        AUTO_V1,
        pending ? ScoringStatus.PENDING_MANUAL_REVIEW : ScoringStatus.GRADED,
        autoScore,
        maxScore,
        scoredAt,
        pending ? null : gradedAt,
        items);
  }

  private static boolean hasPending(List<ItemResult> items) {
    return items.stream().anyMatch(item -> item.outcome() == ItemOutcome.PENDING_MANUAL_REVIEW);
  }
}
