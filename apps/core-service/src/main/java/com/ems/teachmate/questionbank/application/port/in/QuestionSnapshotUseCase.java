package com.ems.teachmate.questionbank.application.port.in;

import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/** Server-side boundary. Callers must authorize the assessment/attempt before invoking. */
public interface QuestionSnapshotUseCase {
  Question revision(TenantContext tenant, UUID questionId, int version);

  Question publish(TenantContext tenant, UUID assessmentId, UUID questionId, int expectedVersion);

  Question published(TenantContext tenant, UUID assessmentId, UUID questionId);

  void recordAttempt(TenantContext tenant, UUID assessmentId, UUID attemptId, UUID questionId);
}
