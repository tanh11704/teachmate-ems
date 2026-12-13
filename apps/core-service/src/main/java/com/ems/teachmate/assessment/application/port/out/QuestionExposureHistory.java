package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.QuestionExposureStats;
import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;

/** Internal only. Submission callers must verify tenant, assignment and student authorization. */
public interface QuestionExposureHistory {
  Map<UUID, QuestionExposureStats> find(
      TenantContext tenant, UUID studentAccountId, Collection<UUID> questionIds);

  /**
   * Record canonical question IDs only after a qualifying attempt submission, never at
   * start/preview. The caller supplies the server submission instant, not a client timestamp.
   * Retries are idempotent.
   */
  void recordExposure(
      TenantContext tenant,
      UUID studentAccountId,
      UUID attemptId,
      UUID questionId,
      Instant submittedAt);

  void reviseOutcome(
      TenantContext tenant,
      UUID attemptId,
      UUID questionId,
      ExposureOutcome outcome,
      Instant recordedAt);

  void recordOutcome(
      TenantContext tenant,
      UUID attemptId,
      UUID questionId,
      ExposureOutcome outcome,
      Instant recordedAt);
}
