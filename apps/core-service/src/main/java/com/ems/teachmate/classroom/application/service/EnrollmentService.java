package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.EnrollmentUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomJoinStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.JoinPreview;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejection;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.identity.application.port.in.StudentAccessUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EnrollmentService implements EnrollmentUseCase {
  private final EnrollmentStore enrollments;
  private final ClassroomJoinStore joinTargets;
  private final StudentAccessUseCase students;
  private final DomainEventPublisher events;
  private final Clock clock;
  private final EnrollmentLifecycleStore lifecycle;
  private final EnrollmentStatusEvents statusEvents;

  @Override
  @Transactional(readOnly = true)
  public JoinPreview preview(TenantContext tenant, String code) {
    requireStudent(tenant);
    JoinTarget target = target(code, false);
    validate(target, tenant.accountId());
    return new JoinPreview(target.id(), target.name(), target.subject(), target.gradeLevel());
  }

  @Override
  @Transactional(timeout = 5)
  public Enrollment join(TenantContext tenant, String code, UUID classroomId) {
    requireStudent(tenant);
    JoinTarget target = target(code, true);
    if (!target.id().equals(classroomId)) throw EnrollmentRejectedException.invalidCode();
    Optional<Enrollment> existing = validate(target, tenant.accountId());
    if (existing.isPresent()) {
      Enrollment before = existing.get();
      if (before.status() == EnrollmentStatus.ACTIVE) return before;
      TenantContext classroomTenant =
          new TenantContext(target.workspaceId(), tenant.accountId(), tenant.correlationId());
      Instant now = clock.instant();
      Enrollment restored =
          lifecycle.setStatus(
              classroomTenant, target.id(), before.id(), EnrollmentStatus.ACTIVE, now);
      statusEvents.publish(classroomTenant, restored, before.status(), now);
      return restored;
    }
    // The classroom row lock serializes capacity checks and duplicate attempts.
    Enrollment created = enrollments.create(target.workspaceId(), target.id(), tenant.accountId());
    Instant now = clock.instant();
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "classroom.enrollment.created",
            1,
            target.workspaceId(),
            created.id(),
            now,
            now,
            tenant.correlationId(),
            null,
            "core-service",
            Map.of(
                "enrollmentId",
                created.id().toString(),
                "classroomId",
                target.id().toString(),
                "studentId",
                tenant.accountId().toString(),
                "status",
                created.status().name(),
                "joinedAt",
                created.joinedAt().toString())));
    return created;
  }

  private void requireStudent(TenantContext tenant) {
    if (!students.canJoinClassroom(tenant))
      throw new EnrollmentRejectedException(EnrollmentRejection.STUDENT_REQUIRED);
  }

  private JoinTarget target(String code, boolean lock) {
    if (code == null || !code.matches("[A-Z2-9]{8}"))
      throw EnrollmentRejectedException.invalidCode();
    return (lock ? joinTargets.lockByCode(code) : joinTargets.findByCode(code))
        .orElseThrow(EnrollmentRejectedException::invalidCode);
  }

  private Optional<Enrollment> validate(JoinTarget target, UUID studentId) {
    if (students.isSuspended(studentId, target.workspaceId()))
      throw new EnrollmentRejectedException(EnrollmentRejection.STUDENT_SUSPENDED);
    target.requireOpen(clock.instant());
    Optional<Enrollment> existing = enrollments.find(target.workspaceId(), target.id(), studentId);
    if (existing.isPresent() && existing.get().status() == EnrollmentStatus.REMOVED)
      throw new EnrollmentRejectedException(EnrollmentRejection.ENROLLMENT_INACTIVE);
    if (existing.isEmpty() || existing.get().status() != EnrollmentStatus.ACTIVE) {
      target.requireCapacity(enrollments.count(target.workspaceId(), target.id()));
    }
    return existing;
  }
}
