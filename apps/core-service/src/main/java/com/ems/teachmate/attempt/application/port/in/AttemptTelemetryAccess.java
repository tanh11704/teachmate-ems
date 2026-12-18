package com.ems.teachmate.attempt.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface AttemptTelemetryAccess {
  Optional<TelemetryAttempt> findOwned(TenantContext tenant, UUID attemptId);

  record TelemetryAttempt(
      UUID attemptId,
      UUID workspaceId,
      UUID studentId,
      Instant startedAt,
      Instant deadline,
      Map<UUID, Integer> questionVersions,
      Map<UUID, Set<String>> choiceKeys) {
    public TelemetryAttempt {
      questionVersions = Map.copyOf(questionVersions);
      choiceKeys = Map.copyOf(choiceKeys);
    }
  }
}
