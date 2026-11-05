package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.application.query.StudentEnrollmentPage;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentScope;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentLifecycleStore {
  java.util.Optional<UUID> currentStudentOfEnrollment(
      TenantContext tenant, UUID classroomId, UUID enrollmentId);

  boolean hasCurrentEnrollment(UUID studentId, UUID classroomId);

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
