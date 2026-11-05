package com.ems.teachmate.identity.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Account(
    UUID id,
    String email,
    String displayName,
    String passwordHash,
    String googleSubject,
    UUID avatarMediaId,
    AccountStatus status,
    Instant emailVerifiedAt,
    Instant createdAt,
    Instant updatedAt) {
  @Override
  public String toString() {
    return "Account[id="
        + id
        + ", email="
        + email
        + ", passwordHash=<redacted>, status="
        + status
        + "]";
  }
}
