package com.ems.teachmate.analytics.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ConceptEvidence(
    TwinScope scope,
    UUID conceptId,
    String conceptName,
    String subjectName,
    UUID attemptId,
    int scoreVersion,
    UUID assignmentId,
    UUID assessmentId,
    UUID publicationId,
    EvidenceSource sourceType,
    String assignmentKind,
    int itemCount,
    int answeredCount,
    int unansweredCount,
    int pendingReviewCount,
    BigDecimal earnedScore,
    BigDecimal maxScore,
    EvidenceQuality quality,
    Instant observedAt,
    Instant recordedAt,
    UUID sourceEventId,
    String policyVersion) {
  public ConceptEvidence {
    Objects.requireNonNull(scope);
    Objects.requireNonNull(conceptId);
    Objects.requireNonNull(conceptName);
    Objects.requireNonNull(subjectName);
    Objects.requireNonNull(attemptId);
    Objects.requireNonNull(assignmentId);
    Objects.requireNonNull(assessmentId);
    Objects.requireNonNull(publicationId);
    Objects.requireNonNull(sourceType);
    Objects.requireNonNull(quality);
    Objects.requireNonNull(observedAt);
    Objects.requireNonNull(recordedAt);
    if (scoreVersion < 1
        || itemCount <= 0
        || answeredCount < 0
        || unansweredCount < 0
        || answeredCount + unansweredCount != itemCount
        || pendingReviewCount < 0
        || pendingReviewCount > itemCount
        || (quality == EvidenceQuality.VALID && pendingReviewCount != 0)
        || earnedScore.signum() < 0
        || maxScore.signum() <= 0
        || earnedScore.compareTo(maxScore) > 0
        || policyVersion.isBlank()
        || !("STANDARD".equals(assignmentKind) || "SUPPLEMENTARY".equals(assignmentKind))) {
      throw new IllegalArgumentException("Invalid Student Twin concept evidence");
    }
  }
}
