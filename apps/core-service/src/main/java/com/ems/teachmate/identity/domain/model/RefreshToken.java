package com.ems.teachmate.identity.domain.model;

import java.time.Instant;
import java.util.UUID;

public record RefreshToken(
    UUID id,
    UUID familyId,
    UUID accountId,
    String tokenHash,
    Instant expiresAt,
    Instant usedAt,
    Instant revokedAt,
    UUID replacedBy,
    Instant createdAt) {
  public boolean isExpired(Instant now) {
    return !expiresAt.isAfter(now);
  }

  public boolean isInactive() {
    return usedAt != null || revokedAt != null;
  }
}
