package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.application.query.ResultAnswer;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AttemptResults {
  StudentResult forStudent(TenantContext tenant, UUID attemptId);

  record StudentResult(
      UUID attemptId,
      UUID assignmentId,
      String title,
      AssessmentType assessmentType,
      int attemptNumber,
      Instant submittedAt,
      ScoringStatus scoringStatus,
      Feedback feedback,
      Score score,
      List<StudentItem> items,
      Instant regradedAt) {}

  record Feedback(
      boolean available,
      FeedbackReleaseMode releaseMode,
      FeedbackDetailLevel detailLevel,
      LockedReason lockedReason) {}

  enum LockedReason {
    PENDING_MANUAL_REVIEW,
    NOT_RELEASED
  }

  record Score(BigDecimal total, BigDecimal max) {}

  record StudentItem(
      int position,
      UUID questionId,
      QuestionType type,
      String content,
      List<Option> options,
      ResultAnswer studentAnswer,
      ItemOutcome outcome,
      BigDecimal score,
      BigDecimal maxScore,
      ResultAnswer correctAnswer) {}

  record Option(String itemKey, String content) {}
}
