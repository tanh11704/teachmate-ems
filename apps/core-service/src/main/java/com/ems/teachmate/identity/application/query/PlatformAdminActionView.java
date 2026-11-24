package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.*;
import java.time.Instant;
import java.util.*;

public record PlatformAdminActionView(
    UUID id,
    PlatformAdminActionType actionType,
    Actor actor,
    UUID targetAccountId,
    String targetAccountEmail,
    UUID targetWorkspaceId,
    String targetWorkspaceName,
    String previousStatus,
    String newStatus,
    String reason,
    Instant occurredAt) {
  public record Actor(UUID id, String email) {}
}
