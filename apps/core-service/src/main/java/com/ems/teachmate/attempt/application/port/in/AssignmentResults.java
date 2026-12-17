package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.attempt.application.query.ResultAnswer;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AssignmentResults {
  Listing list(TenantContext tenant, UUID assessmentId, UUID assignmentId);

  Detail detail(TenantContext tenant, UUID assessmentId, UUID assignmentId, UUID attemptId);

  ReleaseAction release(TenantContext tenant, UUID assessmentId, UUID assignmentId);

  record Listing(FeedbackRelease release, List<Summary> attempts) {}

  record FeedbackRelease(FeedbackReleaseMode mode, Instant releasedAt, UUID releasedBy) {}

  record ReleaseAction(FeedbackRelease release, boolean created) {}

  record Student(UUID accountId, String displayName) {}

  record Summary(
      UUID attemptId,
      Student student,
      int attemptNumber,
      Instant submittedAt,
      ScoringStatus scoringStatus,
      BigDecimal autoScore,
      BigDecimal maxScore,
      BigDecimal finalScore) {}

  record Detail(
      UUID attemptId,
      UUID assignmentId,
      Student student,
      int attemptNumber,
      Instant submittedAt,
      ScoringStatus scoringStatus,
      Integer scoreVersion,
      String ruleset,
      BigDecimal autoScore,
      BigDecimal maxScore,
      BigDecimal finalScore,
      List<GraderItem> items) {}

  record GraderItem(
      int position,
      UUID questionId,
      int questionVersion,
      QuestionType type,
      ResultAnswer rawAnswer,
      String normalizedAnswer,
      ItemOutcome outcome,
      BigDecimal score,
      BigDecimal maxScore,
      ResultAnswer correctAnswer,
      String gradingGuide,
      int scoreVersion,
      int keyVersion) {}
}
