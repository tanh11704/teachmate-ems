package com.ems.teachmate.identity.application.port.in;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface AccountModerationPort {
  String MODERATION_MANAGE = "MODERATION_MANAGE";

  Map<UUID, AccountDisplay> accounts(Collection<UUID> ids);

  Map<UUID, String> moderatorEmails(UUID actorId, Collection<UUID> ids);

  boolean hasPlatformPermission(UUID actorId, String permission);

  boolean canReport(UUID accountId);

  boolean clearAvatar(UUID actorId, UUID targetId);

  record AccountDisplay(String displayName, String status) {}
}
