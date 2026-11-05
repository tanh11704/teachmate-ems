package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.assessment.domain.model.AssessmentStatus;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.domain.model.PolicyAvailability;
import com.ems.teachmate.assessment.domain.model.PolicyWarning;
import com.ems.teachmate.assessment.domain.model.RepetitionPolicy.RepetitionMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AssessmentPolicyResponses {
  private AssessmentPolicyResponses() {}

  public record PolicyResponse(
      int durationSeconds,
      int maxAttempts,
      FeedbackReleaseMode feedbackReleaseMode,
      FeedbackDetailLevel feedbackDetailLevel,
      boolean shuffleQuestions,
      boolean shuffleAnswers,
      Instant opensAt,
      Instant closesAt,
      int reconnectGraceSeconds,
      RepetitionResponse repetition) {}

  public record RepetitionResponse(
      RepetitionMode mode,
      Integer unseenPercent,
      Integer minReuseIntervalDays,
      Integer maxExposuresPerStudent) {}

  public record PolicySnapshotResponse(
      UUID assessmentId,
      UUID workspaceId,
      int version,
      PolicyResponse policy,
      UUID createdBy,
      Instant createdAt) {}

  public record AssessmentResponse(
      UUID id,
      UUID workspaceId,
      String title,
      AssessmentType type,
      AssessmentStatus status,
      UUID ownerId,
      PolicySnapshotResponse policySnapshot) {}

  public record AssessmentPageResponse(
      List<AssessmentResponse> items, String nextCursor, boolean hasMore) {}

  public record ConfiguredAssessmentResponse(
      UUID id,
      UUID workspaceId,
      String title,
      AssessmentType type,
      AssessmentStatus status,
      UUID ownerId,
      PolicySnapshotResponse policySnapshot,
      List<PolicyWarning> warnings) {}

  public record PolicyPreviewResponse(
      PolicyResponse policy,
      Instant serverTime,
      PolicyAvailability availabilityStatus,
      boolean canStartNow,
      Instant hypotheticalStartAt,
      Instant hypotheticalDeadlineAt,
      Instant latestFullDurationStartAt,
      List<PolicyWarning> warnings) {}
}
