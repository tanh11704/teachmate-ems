package com.ems.teachmate.analytics.domain.model;

import java.util.Objects;
import java.util.UUID;

public record TwinScope(UUID workspaceId, UUID classroomId, UUID studentId) {
  public TwinScope {
    Objects.requireNonNull(workspaceId);
    Objects.requireNonNull(classroomId);
    Objects.requireNonNull(studentId);
  }
}
