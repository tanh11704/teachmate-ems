package com.ems.teachmate.organization.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Invitation(
    UUID id,
    UUID workspaceId,
    String email,
    String role,
    UUID invitedBy,
    String tokenHash,
    String codeHash,
    InvitationStatus status,
    Instant expiresAt,
    Instant createdAt,
    Instant acceptedAt,
    Instant revokedAt) {

  public boolean expiredAt(Instant now) {
    return status == InvitationStatus.PENDING && !expiresAt.isAfter(now);
  }

  public Invitation accept(Instant now) {
    return new Invitation(
        id,
        workspaceId,
        email,
        role,
        invitedBy,
        tokenHash,
        codeHash,
        InvitationStatus.ACCEPTED,
        expiresAt,
        createdAt,
        now,
        revokedAt);
  }

  public Invitation revoke(Instant now) {
    return new Invitation(
        id,
        workspaceId,
        email,
        role,
        invitedBy,
        tokenHash,
        codeHash,
        InvitationStatus.REVOKED,
        expiresAt,
        createdAt,
        acceptedAt,
        now);
  }
}
