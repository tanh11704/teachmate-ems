package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public interface SubmitAttempt {
  Receipt submit(
      TenantContext tenant,
      UUID attemptId,
      UUID key,
      Map<UUID, Integer> answerVersions,
      Instant receivedAt);

  record Receipt(UUID attemptId, Instant submittedAt, String correlationId) {}
}
