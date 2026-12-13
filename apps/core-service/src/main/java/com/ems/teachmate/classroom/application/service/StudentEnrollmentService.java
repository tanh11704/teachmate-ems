package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.StudentEnrollmentUseCase;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.query.CurrentEnrollment;
import com.ems.teachmate.classroom.application.query.CurrentStudentClassroom;
import com.ems.teachmate.classroom.application.query.StudentEnrollmentPage;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejection;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentScope;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.identity.application.port.in.StudentAccessUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudentEnrollmentService implements StudentEnrollmentUseCase {
  private final StudentAccessUseCase students;
  private final EnrollmentLifecycleStore store;
  private final EnrollmentStatusEvents events;
  private final Clock clock;

  @Transactional(readOnly = true)
  public StudentEnrollmentPage mine(TenantContext tenant, int page, int size) {
    requireStudent(tenant);
    return store.studentEnrollments(tenant.accountId(), page, size);
  }

  @Transactional(timeout = 5)
  public Enrollment withdraw(TenantContext tenant, UUID enrollmentId) {
    requireStudent(tenant);
    EnrollmentScope scope =
        store
            .findForStudent(enrollmentId, tenant.accountId())
            .orElseThrow(ClassroomNotFoundException::new);
    TenantContext target =
        new TenantContext(scope.workspaceId(), tenant.accountId(), tenant.correlationId());
    store.lockClass(target, scope.enrollment().classroomId());
    Enrollment before =
        store.findEnrollment(target, scope.enrollment().classroomId(), enrollmentId);
    if (before.status() != EnrollmentStatus.ACTIVE) return before;
    Instant now = clock.instant();
    Enrollment result =
        store.setStatus(
            target, before.classroomId(), enrollmentId, EnrollmentStatus.WITHDRAWN, now);
    events.publish(target, result, before.status(), now);
    return result;
  }

  @Override
  @Transactional(readOnly = true)
  public List<CurrentEnrollment> currentEnrollments(TenantContext tenant, UUID classroomId) {
    return store.currentEnrollments(tenant, classroomId);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, UUID> currentStudentsOfEnrollments(
      TenantContext tenant, UUID classroomId, Collection<UUID> ids) {
    return store.currentStudentsOfEnrollments(tenant, classroomId, ids);
  }

  @Override
  @Transactional(readOnly = true)
  public boolean hasCurrentEnrollment(UUID studentId, UUID workspaceId, UUID classroomId) {
    return store.hasCurrentEnrollment(studentId, workspaceId, classroomId);
  }

  @Override
  @Transactional(readOnly = true)
  public List<CurrentStudentClassroom> currentClassrooms(UUID studentId) {
    return store.currentClassrooms(studentId);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UUID> currentStudentOfEnrollment(
      TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    return store.currentStudentOfEnrollment(tenant, classroomId, enrollmentId);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<UUID> studentOfEnrollment(
      TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    return store.studentOfEnrollment(tenant, classroomId, enrollmentId);
  }

  private void requireStudent(TenantContext tenant) {
    if (!students.canJoinClassroom(tenant))
      throw new EnrollmentRejectedException(EnrollmentRejection.STUDENT_REQUIRED);
  }
}
