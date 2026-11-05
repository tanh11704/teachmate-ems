package com.ems.teachmate.classroom.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public record ClassroomInvitation(
    UUID id,
    UUID workspaceId,
    UUID classroomId,
    UUID studentId,
    UUID createdBy,
    Instant createdAt,
    Instant expiresAt,
    Instant acceptedAt,
    boolean retired) {
  public static final Duration VALIDITY = Duration.ofHours(168);

  public boolean pendingAt(Instant now) {
    return acceptedAt == null && !retired && now.isBefore(expiresAt);
  }
}
