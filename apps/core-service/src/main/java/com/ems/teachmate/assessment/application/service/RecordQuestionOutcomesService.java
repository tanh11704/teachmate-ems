package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.RecordQuestionOutcomes;
import com.ems.teachmate.assessment.application.port.out.QuestionExposureHistory;
import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class RecordQuestionOutcomesService implements RecordQuestionOutcomes {
  private final QuestionExposureHistory exposures;

  @Override
  public void revise(
      TenantContext scope,
      UUID attemptId,
      UUID questionId,
      Instant submittedAt,
      ExposureOutcome outcome,
      Instant recordedAt) {
    exposures.recordExposure(scope, scope.accountId(), attemptId, questionId, submittedAt);
    exposures.reviseOutcome(scope, attemptId, questionId, outcome, recordedAt);
  }

  @Override
  public void record(
      TenantContext scope,
      UUID attemptId,
      UUID questionId,
      Instant submittedAt,
      ExposureOutcome outcome,
      Instant recordedAt) {
    exposures.recordExposure(scope, scope.accountId(), attemptId, questionId, submittedAt);
    if (outcome != null) exposures.recordOutcome(scope, attemptId, questionId, outcome, recordedAt);
  }
}
