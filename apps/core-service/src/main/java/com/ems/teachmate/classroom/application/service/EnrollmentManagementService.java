package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomAccess;
import com.ems.teachmate.classroom.application.port.in.EnrollmentManagementUseCase;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.JoinSettingsView;
import com.ems.teachmate.classroom.domain.exception.ArchivedClassroomModificationException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejection;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.identity.application.port.in.StudentAccessUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EnrollmentManagementService implements EnrollmentManagementUseCase {
  private final ClassroomAccess access;
  private final EnrollmentLifecycleStore store;
  private final EnrollmentStore enrollments;
  private final EnrollmentStatusEvents events;
  private final Clock clock;
  private final JoinCodeGenerator codes;
  private final StudentAccessUseCase students;

  @Transactional(readOnly = true)
  public JoinSettingsView settings(TenantContext tenant, UUID classroomId) {
    access.requireReadable(tenant, classroomId);
    return view(tenant, store.findClass(tenant, classroomId));
  }

  @Transactional(timeout = 5)
  public JoinSettingsView configure(
      TenantContext tenant, UUID classroomId, Integer capacity, Instant expiry) {
    access.requireManageable(tenant, classroomId);
    requireActive(store.lockClass(tenant, classroomId));
    if (capacity != null
        && (capacity < 1 || enrollments.count(tenant.tenantId(), classroomId) > capacity))
      throw new EnrollmentRejectedException(EnrollmentRejection.CAPACITY_TOO_SMALL);
    return view(tenant, store.updatePolicy(tenant, classroomId, capacity, expiry));
  }

  @Transactional(timeout = 5)
  public JoinSettingsView rotate(TenantContext tenant, UUID classroomId) {
    access.requireManageable(tenant, classroomId);
    requireActive(store.lockClass(tenant, classroomId));
    return view(tenant, store.rotateCode(tenant, classroomId, codes.generate(tenant)));
  }

  @Transactional(timeout = 5)
  public Enrollment remove(TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    access.requireManageable(tenant, classroomId);
    store.lockClass(tenant, classroomId);
    Enrollment before = store.findEnrollment(tenant, classroomId, enrollmentId);
    if (before.status() == EnrollmentStatus.REMOVED) return before;
    Instant now = clock.instant();
    Enrollment result =
        store.setStatus(tenant, classroomId, enrollmentId, EnrollmentStatus.REMOVED, now);
    events.publish(tenant, result, before.status(), now);
    return result;
  }

  @Transactional(timeout = 5)
  public Enrollment restore(TenantContext tenant, UUID classroomId, UUID enrollmentId) {
    access.requireManageable(tenant, classroomId);
    JoinTarget target = store.lockClass(tenant, classroomId);
    requireActive(target);
    Enrollment before = store.findEnrollment(tenant, classroomId, enrollmentId);
    if (before.status() == EnrollmentStatus.ACTIVE) return before;
    if (students.isSuspended(before.studentId(), tenant.tenantId()))
      throw new EnrollmentRejectedException(EnrollmentRejection.STUDENT_SUSPENDED);
    if (!students.canRestoreClassroomEnrollment(before.studentId()))
      throw new EnrollmentRejectedException(EnrollmentRejection.STUDENT_REQUIRED);
    target.requireCapacity(enrollments.count(tenant.tenantId(), classroomId));
    Instant now = clock.instant();
    Enrollment result =
        store.setStatus(tenant, classroomId, enrollmentId, EnrollmentStatus.ACTIVE, now);
    events.publish(tenant, result, before.status(), now);
    return result;
  }

  private void requireActive(JoinTarget target) {
    if (target.status() == ClassroomStatus.ARCHIVED)
      throw new ArchivedClassroomModificationException();
  }

  private JoinSettingsView view(TenantContext tenant, JoinTarget target) {
    return new JoinSettingsView(
        target.id(),
        store.currentCode(tenant, target.id()),
        target.capacity(),
        target.joinCodeExpiresAt());
  }
}
