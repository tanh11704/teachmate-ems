package com.ems.teachmate.attempt.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Attempt(
    UUID id,
    UUID workspaceId,
    UUID assignmentId,
    UUID assessmentId,
    UUID publicationId,
    int policyVersion,
    int itemsVersion,
    UUID studentId,
    int attemptNumber,
    int maxAttempts,
    AttemptStatus status,
    Instant startedAt,
    Instant deadline,
    Instant windowOpensAt,
    Instant windowClosesAt,
    int durationSeconds,
    boolean shuffleQuestions,
    boolean shuffleAnswers,
    UUID accommodationRevisionId,
    int extraTimeSeconds) {

  public Attempt {
    Objects.requireNonNull(id);
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(assignmentId);
    Objects.requireNonNull(assessmentId);
    Objects.requireNonNull(publicationId);
    Objects.requireNonNull(studentId);
    Objects.requireNonNull(status);
    if (policyVersion < 1
        || itemsVersion < 1
        || maxAttempts < 1
        || maxAttempts > 100
        || attemptNumber < 1
        || attemptNumber > maxAttempts
        || durationSeconds < 0
        || durationSeconds > 604800
        || startedAt.isBefore(windowOpensAt)
        || !startedAt.isBefore(windowClosesAt)
        || !startedAt.isBefore(deadline)
        || extraTimeSeconds < 0
        || (accommodationRevisionId == null && extraTimeSeconds != 0)
        || !deadline.equals(
            baseDeadline(startedAt, windowClosesAt, durationSeconds)
                .plusSeconds(extraTimeSeconds))) {
      throw new IllegalArgumentException("Invalid attempt snapshot");
    }
  }

  public boolean deadlineExtendedBeyondClose() {
    return deadline.isAfter(windowClosesAt);
  }

  private static Instant baseDeadline(Instant startedAt, Instant closesAt, int durationSeconds) {
    if (durationSeconds == 0) return closesAt;
    Instant timedDeadline = startedAt.plusSeconds(durationSeconds);
    return timedDeadline.isBefore(closesAt) ? timedDeadline : closesAt;
  }

  public boolean expiredAt(Instant now) {
    return !now.isBefore(deadline);
  }
}
