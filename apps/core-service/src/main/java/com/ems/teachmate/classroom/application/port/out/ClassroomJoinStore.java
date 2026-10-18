package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.domain.model.JoinTarget;
import java.util.Optional;

public interface ClassroomJoinStore {
  // A join code is a capability: this is the only cross-workspace classroom lookup.
  Optional<JoinTarget> findByCode(String code);

  Optional<JoinTarget> lockByCode(String code);
}
