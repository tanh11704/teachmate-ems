package com.ems.teachmate.organization.application.query;

import com.ems.teachmate.organization.domain.model.Invitation;
import com.ems.teachmate.organization.domain.model.InvitationStatus;
import java.time.Instant;
import java.util.UUID;

public record InvitationView(
    UUID id,
    UUID workspaceId,
    String email,
    String role,
    InvitationStatus status,
    Instant expiresAt,
    Instant createdAt,
    Instant acceptedAt) {
  public static InvitationView from(Invitation invitation, Instant now) {
    InvitationStatus status =
        invitation.expiredAt(now) ? InvitationStatus.EXPIRED : invitation.status();
    return new InvitationView(
        invitation.id(),
        invitation.workspaceId(),
        invitation.email(),
        invitation.role(),
        status,
        invitation.expiresAt(),
        invitation.createdAt(),
        invitation.acceptedAt());
  }
}
