package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.classroom.application.query.CurrentStudentClassroom;
import com.ems.teachmate.classroom.application.query.StudentEnrollmentPage;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentScope;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentLifecycleStore {
  Optional<UUID> studentOfEnrollment(TenantContext tenant, UUID classroomId, UUID enrollmentId);

  Optional<UUID> currentStudentOfEnrollment(
      TenantContext tenant, UUID classroomId, UUID enrollmentId);

  List<CurrentEnrollment> currentEnrollments(TenantContext tenant, UUID classroomId);

  Map<UUID, UUID> currentStudentsOfEnrollments(
      TenantContext tenant, UUID classroomId, Collection<UUID> enrollmentIds);

  boolean hasCurrentEnrollment(UUID studentId, UUID workspaceId, UUID classroomId);

  List<CurrentStudentClassroom> currentClassrooms(UUID studentId);

  String currentCode(TenantContext tenant, UUID classroomId);

  JoinTarget findClass(TenantContext tenant, UUID classroomId);

  JoinTarget lockClass(TenantContext tenant, UUID classroomId);

  JoinTarget updatePolicy(TenantContext tenant, UUID classroomId, Integer capacity, Instant expiry);

  JoinTarget rotateCode(TenantContext tenant, UUID classroomId, String code);

  Enrollment findEnrollment(TenantContext tenant, UUID classroomId, UUID enrollmentId);

  Enrollment setStatus(
      TenantContext tenant,
      UUID classroomId,
      UUID enrollmentId,
      EnrollmentStatus status,
      Instant now);

  Optional<EnrollmentScope> findForStudent(UUID enrollmentId, UUID studentId);

  StudentEnrollmentPage studentEnrollments(UUID studentId, int page, int size);
}
