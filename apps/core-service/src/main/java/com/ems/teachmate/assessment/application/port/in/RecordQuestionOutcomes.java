package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.UUID;

/** Records exposure and, when finalized, an outcome for an authorized submission. */
public interface RecordQuestionOutcomes {
  /** Replaces the reporting projection of a score while the attempt is locked. */
  void revise(
      TenantContext scope,
      UUID attemptId,
      UUID questionId,
      Instant submittedAt,
      ExposureOutcome outcome,
      Instant recordedAt);

  void record(
      TenantContext scope,
      UUID attemptId,
      UUID questionId,
      Instant submittedAt,
      ExposureOutcome outcome,
      Instant recordedAt);
}
