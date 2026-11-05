package com.ems.teachmate.identity.domain.model;

import java.time.Duration;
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

  public boolean isRevoked() {
    return revokedAt != null;
  }

  public boolean isRotated() {
    return usedAt != null;
  }

  public boolean wasRotatedWithin(Duration grace, Instant now) {
    return isRotated() && !usedAt.plus(grace).isBefore(now);
  }
}
