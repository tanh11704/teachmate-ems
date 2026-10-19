package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.application.command.AuthorizedAssessmentContext;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.PublishedQuestionReference;
import com.ems.teachmate.questionbank.application.query.QuestionGradingKey;
import com.ems.teachmate.questionbank.application.query.QuestionUsagePage;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/**
 * Bank reads use current bank authorization. Published reads trust assessment-issued capabilities.
 */
public interface QuestionSnapshotUseCase {
  Question revision(TenantContext tenant, UUID questionId, int version);

  PublishedQuestionReference publish(
      TenantContext tenant,
      AuthorizedAssessmentContext assessment,
      UUID questionId,
      int expectedVersion);

  AttemptQuestionContent contentForAttempt(AuthorizedAssessmentContext assessment, UUID questionId);

  QuestionGradingKey gradingKey(AuthorizedAssessmentContext assessment, UUID questionId);

  void recordAttempt(AuthorizedAssessmentContext assessment, UUID questionId);

  QuestionUsagePage usageForAssessment(
      AuthorizedAssessmentContext assessment, UUID questionId, int page, int size);

  QuestionUsagePage usage(TenantContext tenant, UUID questionId, int version, int page, int size);
}
