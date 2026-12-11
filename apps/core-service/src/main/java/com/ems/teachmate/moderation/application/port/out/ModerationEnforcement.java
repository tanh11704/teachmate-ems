package com.ems.teachmate.moderation.application.port.out;

import java.util.UUID;

public interface ModerationEnforcement {
  void hideAvatar(UUID actorId, UUID accountId);

  UUID lock(UUID actorId, UUID accountId, String reason, String correlationId);

  void reverseLock(
      UUID actorId, UUID accountId, UUID lockActionId, String reason, String correlationId);
}
