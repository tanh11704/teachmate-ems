package com.ems.teachmate.classroom.application.port.in;

import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.classroom.application.query.CurrentStudentClassroom;
import com.ems.teachmate.classroom.application.query.StudentEnrollmentPage;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface StudentEnrollmentUseCase {
  Optional<UUID> currentStudentOfEnrollment(
      TenantContext tenant, UUID classroomId, UUID enrollmentId);

  List<CurrentEnrollment> currentEnrollments(TenantContext tenant, UUID classroomId);

  Map<UUID, UUID> currentStudentsOfEnrollments(
      TenantContext tenant, UUID classroomId, Collection<UUID> enrollmentIds);

  /** Internal account-scoped check for one classroom in the server-resolved workspace. */
  boolean hasCurrentEnrollment(UUID studentId, UUID workspaceId, UUID classroomId);

  /** Internal account-scoped lookup. The caller must authorize the student. */
  List<CurrentStudentClassroom> currentClassrooms(UUID studentId);

  /** Includes former enrollments. The caller must authorize classroom access. */
  Optional<UUID> studentOfEnrollment(TenantContext tenant, UUID classroomId, UUID enrollmentId);

  StudentEnrollmentPage mine(TenantContext tenant, int page, int size);

  Enrollment withdraw(TenantContext tenant, UUID enrollmentId);
}
