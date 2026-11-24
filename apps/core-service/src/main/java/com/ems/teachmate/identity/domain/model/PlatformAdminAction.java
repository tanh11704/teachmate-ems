package com.ems.teachmate.identity.domain.model;

import com.ems.teachmate.identity.domain.exception.InvalidPlatformAdminRequestException;
import java.time.Instant;
import java.util.UUID;

public record PlatformAdminAction(
    UUID id,
    UUID actorAccountId,
    PlatformAdminActionType actionType,
    UUID targetAccountId,
    UUID targetWorkspaceId,
    String previousStatus,
    String newStatus,
    String reason,
    String correlationId,
    Instant occurredAt) {
  public PlatformAdminAction {
    if (id == null
        || actorAccountId == null
        || actionType == null
        || previousStatus == null
        || newStatus == null
        || occurredAt == null
        || reason == null
        || reason.isBlank()
        || reason.length() > 500) throw new InvalidPlatformAdminRequestException();
    boolean account =
        actionType == PlatformAdminActionType.ACCOUNT_LOCKED
            || actionType == PlatformAdminActionType.ACCOUNT_UNLOCKED;
    if (account
        ? targetAccountId == null || targetWorkspaceId != null
        : targetAccountId != null || targetWorkspaceId == null)
      throw new InvalidPlatformAdminRequestException();
  }
}
