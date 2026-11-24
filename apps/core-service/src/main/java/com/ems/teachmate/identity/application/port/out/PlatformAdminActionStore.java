package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.model.PlatformAdminAction;
import java.util.UUID;

public interface PlatformAdminActionStore {
  PlatformAdminActionView append(PlatformAdminAction action);

  PlatformAdminActionPage find(
      UUID accountId, UUID workspaceId, int limit, PlatformAdminActionCursor cursor);

  PlatformAdminActionView latestFor(UUID accountId, UUID workspaceId);
}
