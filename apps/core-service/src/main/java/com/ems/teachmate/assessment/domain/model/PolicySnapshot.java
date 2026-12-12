package com.ems.teachmate.assessment.domain.model;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import java.time.Instant;
import java.util.UUID;

public record PolicySnapshot(
    UUID assessmentId,
    UUID workspaceId,
    int version,
    AssessmentPolicy policy,
    UUID createdBy,
    Instant createdAt) {
  public PolicySnapshot {
    if (assessmentId == null
        || workspaceId == null
        || version < 1
        || policy == null
        || createdBy == null
        || createdAt == null)
      throw new AssessmentPolicyException(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY, null);
  }

  public PolicySnapshot withWindow(Instant opensAt, Instant closesAt) {
    return new PolicySnapshot(
        assessmentId,
        workspaceId,
        version,
        new AssessmentPolicy(
            policy.durationSeconds(),
            policy.maxAttempts(),
            policy.feedbackReleaseMode(),
            policy.feedbackDetailLevel(),
            policy.shuffleQuestions(),
            policy.shuffleAnswers(),
            opensAt,
            closesAt,
            policy.reconnectGraceSeconds(),
            policy.repetition()),
        createdBy,
        createdAt);
  }
}
