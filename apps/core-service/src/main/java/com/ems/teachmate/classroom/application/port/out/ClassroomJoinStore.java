package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.domain.model.JoinTarget;
import java.util.Optional;
import java.util.UUID;

public interface ClassroomJoinStore {
  // A join code is a capability: this is the only cross-workspace classroom lookup.
  Optional<JoinTarget> lockByCode(String code);

  boolean hasConsent(UUID workspaceId, UUID studentId);
}
