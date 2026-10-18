package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentPage;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentStore {
  Optional<Enrollment> find(UUID workspaceId, UUID classroomId, UUID studentId);

  long count(UUID workspaceId, UUID classroomId);

  Enrollment create(UUID workspaceId, UUID classroomId, UUID studentId);

  EnrollmentPage roster(UUID workspaceId, UUID classroomId, int page, int size);
}
