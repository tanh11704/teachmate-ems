package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.attempt.application.port.in.AttemptTelemetryAccess;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AttemptTelemetryAccessService implements AttemptTelemetryAccess {
  private final OwnedAttemptLoader owned;
  private final AttemptStore store;

  @Override
  @Transactional(readOnly = true)
  public Optional<TelemetryAttempt> findOwned(TenantContext tenant, UUID attemptId) {
    Attempt attempt;
    try {
      attempt = owned.load(tenant, attemptId);
    } catch (AttemptException exception) {
      return Optional.empty();
    }
    Map<UUID, Integer> versions = new HashMap<>();
    Map<UUID, Set<String>> choiceKeys = new HashMap<>();
    for (AttemptItem item : store.items(attempt)) {
      versions.put(item.questionId(), item.questionVersion());
      choiceKeys.put(item.questionId(), Set.copyOf(item.answerOrder()));
    }
    return Optional.of(
        new TelemetryAttempt(
            attempt.id(),
            attempt.workspaceId(),
            attempt.studentId(),
            attempt.startedAt(),
            attempt.deadline(),
            versions,
            choiceKeys));
  }
}
