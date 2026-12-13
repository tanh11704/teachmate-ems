package com.ems.teachmate.attempt.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface FeedbackReleaseStore {
  Optional<Release> find(UUID workspaceId, UUID assignmentId);

  boolean insertIfAbsent(UUID workspaceId, UUID assignmentId, Release release);

  record Release(Instant releasedAt, UUID releasedBy, String correlationId) {}
}
