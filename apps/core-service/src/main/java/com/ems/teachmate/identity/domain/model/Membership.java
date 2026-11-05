package com.ems.teachmate.identity.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Membership(
    UUID id,
    UUID accountId,
    UUID workspaceId,
    String role,
    MembershipStatus status,
    Instant createdAt) {
  public Membership withRole(String newRole) {
    return new Membership(id, accountId, workspaceId, newRole, status, createdAt);
  }

  public Membership withStatus(MembershipStatus newStatus) {
    return new Membership(id, accountId, workspaceId, role, newStatus, createdAt);
  }
}
