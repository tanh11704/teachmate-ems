package com.ems.teachmate.moderation.application.port.out;

import com.ems.teachmate.moderation.application.query.ModerationViews.Target;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface ModerationTargetDirectory {
  Map<UUID, Target> targets(Collection<UUID> ids);

  Map<UUID, String> moderatorEmails(UUID actorId, Collection<UUID> ids);
}
