package com.ems.teachmate.guardian.domain.model;

import com.ems.teachmate.guardian.domain.exception.GuardianLinkStateConflictException;
import java.time.Instant;
import java.util.UUID;

public record GuardianLink(
    UUID id,
    UUID parentAccountId,
    UUID studentAccountId,
    UUID invitationId,
    GuardianLinkStatus status,
    Instant linkedAt,
    Instant revokedAt,
    UUID revokedBy,
    String revokeReason) {
  public static GuardianLink activate(UUID parent, UUID student, UUID invitation, Instant now) {
    return new GuardianLink(
        UUID.randomUUID(),
        parent,
        student,
        invitation,
        GuardianLinkStatus.ACTIVE,
        now,
        null,
        null,
        null);
  }

  public GuardianLink revoke(Instant now, UUID actor, String reason) {
    if (status != GuardianLinkStatus.ACTIVE) throw new GuardianLinkStateConflictException();
    return new GuardianLink(
        id,
        parentAccountId,
        studentAccountId,
        invitationId,
        GuardianLinkStatus.REVOKED,
        linkedAt,
        now,
        actor,
        reason);
  }
}
