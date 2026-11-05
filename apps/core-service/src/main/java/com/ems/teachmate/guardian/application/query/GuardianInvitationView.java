package com.ems.teachmate.guardian.application.query;

import com.ems.teachmate.guardian.domain.model.*;
import java.time.Instant;
import java.util.UUID;

public record GuardianInvitationView(
    UUID id,
    InitiatorType initiatorType,
    String parentEmail,
    String status,
    Instant expiresAt,
    Instant createdAt,
    Instant acceptedAt,
    Instant revokedAt) {
  public static GuardianInvitationView from(GuardianInvitation i, Instant now) {
    return new GuardianInvitationView(
        i.id(),
        i.initiatorType(),
        i.parentEmail(),
        i.expiredAt(now) ? "EXPIRED" : i.status().name(),
        i.expiresAt(),
        i.createdAt(),
        i.acceptedAt(),
        i.revokedAt());
  }
}
