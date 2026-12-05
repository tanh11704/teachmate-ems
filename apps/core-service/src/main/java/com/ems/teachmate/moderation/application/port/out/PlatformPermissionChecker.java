package com.ems.teachmate.moderation.application.port.out;

import java.util.UUID;

public interface PlatformPermissionChecker {
  boolean isModerator(UUID actorId);

  boolean canManageSystem(UUID actorId);

  boolean isActive(UUID actorId);

  boolean canReport(UUID actorId);
}
