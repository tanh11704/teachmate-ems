package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;

/** Published access is independently verified through AssessmentAccessVerifier on every call. */
public interface QuestionSnapshotUseCase {
  Question revision(TenantContext tenant, UUID questionId, int version);

  List<QuestionRevisionConcept> revisionConcepts(
      TenantContext tenant, UUID questionId, int version);

  PublishedQuestionReference publish(
      TenantContext tenant, UUID assessmentId, UUID questionId, int expectedVersion);

  List<PublishedQuestionConcepts> publishedConcepts(
      TenantContext tenant, UUID publicationId, List<QuestionVersionRef> refs);

  /** Internal access to concept labels from the submitted attempt's pinned revisions. */
  List<PublishedQuestionConcepts> publishedConceptsForAttempt(
      TenantContext tenant, UUID publicationId, UUID attemptId, List<QuestionVersionRef> refs);

  AttemptQuestionContent contentForAttempt(
      TenantContext tenant, UUID assessmentId, UUID attemptId, UUID questionId);

  List<AttemptQuestionContent> contentForItemAnalysis(
      TenantContext tenant, UUID publicationId, List<UUID> questionIds);

  QuestionGradingKey gradingKey(TenantContext tenant, UUID assessmentId, UUID questionId);

  /**
   * Internal only. The caller controls whether the result can be projected into learner feedback.
   */
  QuestionGradingKey gradingKeyForAttempt(
      TenantContext tenant, UUID publicationId, UUID attemptId, UUID questionId);

  QuestionGradingKey correctionCandidate(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion);

  QuestionGradingKey recordCorrection(
      TenantContext tenant, UUID publicationId, UUID questionId, int toVersion, String reason);

  /** Internal key lookup. A null version selects the latest recorded correction or the pin. */
  QuestionGradingKey gradingKeyAt(
      TenantContext tenant, UUID publicationId, UUID attemptId, UUID questionId, Integer version);

  void recordAttempt(TenantContext tenant, UUID assessmentId, UUID attemptId, UUID questionId);

  QuestionUsagePage usageForAssessment(
      TenantContext tenant, UUID assessmentId, UUID questionId, int page, int size);

  QuestionUsagePage usage(TenantContext tenant, UUID questionId, int version, int page, int size);
}
