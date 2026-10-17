package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentStore {
  // A join code is a capability: this is the only cross-workspace classroom lookup.
  Optional<JoinTarget> lockByCode(String code);

  Optional<Enrollment> find(UUID workspaceId, UUID classroomId, UUID studentId);

  long count(UUID workspaceId, UUID classroomId);

  boolean hasConsent(UUID workspaceId, UUID studentId);

  Enrollment create(UUID workspaceId, UUID classroomId, UUID studentId);

  List<Enrollment> roster(UUID workspaceId, UUID classroomId);
}
