package com.ems.teachmate.guardian.domain.model;

import com.ems.teachmate.guardian.domain.exception.*;
import java.time.Instant;
import java.util.UUID;

public record GuardianInvitation(
    UUID id,
    UUID studentAccountId,
    String parentEmail,
    InitiatorType initiatorType,
    UUID initiatedBy,
    UUID sourceWorkspaceId,
    UUID sourceClassroomId,
    String tokenHash,
    String codeHash,
    GuardianInvitationStatus status,
    Instant expiresAt,
    Instant createdAt,
    Instant acceptedAt,
    UUID acceptedBy,
    Instant revokedAt) {
  public boolean expiredAt(Instant now) {
    return status == GuardianInvitationStatus.PENDING && !expiresAt.isAfter(now);
  }

  public GuardianInvitation accept(Instant now, UUID parentId) {
    if (expiredAt(now)) throw new GuardianInvitationExpiredException();
    if (status != GuardianInvitationStatus.PENDING)
      throw new GuardianInvitationUnavailableException();
    return new GuardianInvitation(
        id,
        studentAccountId,
        parentEmail,
        initiatorType,
        initiatedBy,
        sourceWorkspaceId,
        sourceClassroomId,
        tokenHash,
        codeHash,
        GuardianInvitationStatus.ACCEPTED,
        expiresAt,
        createdAt,
        now,
        parentId,
        null);
  }

  public GuardianInvitation revoke(Instant now) {
    if (status != GuardianInvitationStatus.PENDING)
      throw new GuardianInvitationUnavailableException();
    return new GuardianInvitation(
        id,
        studentAccountId,
        parentEmail,
        initiatorType,
        initiatedBy,
        sourceWorkspaceId,
        sourceClassroomId,
        tokenHash,
        codeHash,
        GuardianInvitationStatus.REVOKED,
        expiresAt,
        createdAt,
        null,
        null,
        now);
  }

  @Override
  public String toString() {
    return "GuardianInvitation[id=" + id + ", status=" + status + "]";
  }
}
