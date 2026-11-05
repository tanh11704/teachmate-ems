package com.ems.teachmate.identity.domain.model;

import java.time.Instant;
import java.util.UUID;

public record EmailVerification(
    UUID id,
    UUID accountId,
    String tokenHash,
    String passwordHash,
    OnboardingIntent intent,
    Instant expiresAt,
    Instant consumedAt,
    Instant createdAt) {
  public boolean isUsable(Instant now) {
    return consumedAt == null && expiresAt.isAfter(now);
  }

  @Override
  public String toString() {
    return "EmailVerification[id=" + id + ", credentials=<redacted>]";
  }
}
