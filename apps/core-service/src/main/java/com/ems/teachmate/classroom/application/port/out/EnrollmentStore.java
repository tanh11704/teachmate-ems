package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentStore {
  Optional<Enrollment> find(UUID workspaceId, UUID classroomId, UUID studentId);

  long count(UUID workspaceId, UUID classroomId);

  Enrollment create(UUID workspaceId, UUID classroomId, UUID studentId);

  List<Enrollment> roster(UUID workspaceId, UUID classroomId);
}
