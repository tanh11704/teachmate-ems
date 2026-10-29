package com.ems.teachmate.identity.domain.model;

import com.ems.teachmate.identity.domain.exception.InvalidAccessControlChangeException;
import java.time.Instant;
import java.util.UUID;

public record AccessControlChange(
    UUID id,
    UUID actorAccountId,
    AccessControlChangeType changeType,
    String roleCode,
    UUID targetAccountId,
    UUID workspaceId,
    AccessControlSnapshot previousValue,
    AccessControlSnapshot newValue,
    Instant changedAt) {
  public AccessControlChange {
    if (id == null
        || actorAccountId == null
        || changeType == null
        || newValue == null
        || changedAt == null) throw new InvalidAccessControlChangeException();
    boolean accountChange = changeType == AccessControlChangeType.ACCOUNT_OVERRIDES_REPLACED;
    if (accountChange
        ? roleCode != null || targetAccountId == null || workspaceId == null
        : roleCode == null || roleCode.isBlank() || targetAccountId != null || workspaceId != null)
      throw new InvalidAccessControlChangeException();
  }
}
