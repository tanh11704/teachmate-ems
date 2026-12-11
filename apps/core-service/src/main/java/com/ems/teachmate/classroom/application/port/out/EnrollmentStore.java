package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.application.query.EnrollmentStint;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentPage;
import com.ems.teachmate.classroom.domain.model.EnrollmentPeriod;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentStore {
  List<UUID> workspacesWithEnrollmentBetween(Instant from, Instant to);

  List<EnrollmentStint> stintsBetween(UUID workspaceId, Instant from, Instant to);

  Optional<Enrollment> find(UUID workspaceId, UUID classroomId, UUID studentId);

  Map<UUID, List<EnrollmentPeriod>> periods(UUID workspaceId, List<UUID> enrollmentIds);

  Map<UUID, Enrollment> findByStudents(
      UUID workspaceId, UUID classroomId, java.util.Collection<UUID> studentIds);

  long count(UUID workspaceId, UUID classroomId);

  Enrollment create(UUID workspaceId, UUID classroomId, UUID studentId);

  EnrollmentPage roster(UUID workspaceId, UUID classroomId, int page, int size);
}
