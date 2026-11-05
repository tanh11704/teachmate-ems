package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomInvitationUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomInvitationStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentLifecycleStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.ClassroomInvitationPage;
import com.ems.teachmate.classroom.domain.exception.ClassroomInvitationRejectedException;
import com.ems.teachmate.classroom.domain.exception.ClassroomNotFoundException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejection;
import com.ems.teachmate.classroom.domain.model.ClassroomInvitation;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.identity.application.port.in.StudentAccessUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ClassroomInvitationService implements ClassroomInvitationUseCase {
  private final ClassroomInvitationStore invitations;
  private final EnrollmentLifecycleStore lifecycle;
  private final EnrollmentStore enrollments;
  private final StudentAccessUseCase students;
  private final EnrollmentCreatedEvents events;
  private final Clock clock;

  @Transactional(readOnly = true)
  public ClassroomInvitationPage list(TenantContext tenant, int page, int size) {
    requireStudent(tenant);
    return invitations.list(tenant.accountId(), clock.instant(), page, size);
  }

  @Transactional(timeout = 5)
  public Enrollment accept(TenantContext tenant, UUID invitationId) {
    requireStudent(tenant);
    ClassroomInvitation invitation =
        invitations
            .forStudent(invitationId, tenant.accountId())
            .orElseThrow(ClassroomNotFoundException::new);
    TenantContext targetTenant =
        new TenantContext(invitation.workspaceId(), tenant.accountId(), tenant.correlationId());
    JoinTarget target = lifecycle.lockClass(targetTenant, invitation.classroomId());
    // Every writer of invitation state holds this classroom lock.
    invitation =
        invitations
            .forStudent(invitationId, tenant.accountId())
            .orElseThrow(ClassroomNotFoundException::new);
    if (students.isSuspended(tenant.accountId(), target.workspaceId()))
      throw new EnrollmentRejectedException(EnrollmentRejection.STUDENT_SUSPENDED);
    Instant now = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    Optional<Enrollment> existing =
        enrollments.find(target.workspaceId(), target.id(), tenant.accountId());
    // An already completed acceptance is a retry, never another state transition.
    if (invitation.acceptedAt() != null
        && existing.isPresent()
        && existing.get().status() == EnrollmentStatus.ACTIVE) return existing.get();
    if (!invitation.pendingAt(now))
      throw new ClassroomInvitationRejectedException(
          "CLASSROOM_INVITATION_EXPIRED",
          "Lời mời đã hết hạn. Vui lòng liên hệ giáo viên để được mời lại.");
    if (target.status() == com.ems.teachmate.classroom.domain.model.ClassroomStatus.ARCHIVED)
      throw new EnrollmentRejectedException(EnrollmentRejection.CLASSROOM_ARCHIVED);
    if (target.joinCodeExpiresAt() != null && !target.joinCodeExpiresAt().isAfter(now))
      throw new ClassroomInvitationRejectedException(
          "CLASSROOM_ADMISSION_CLOSED",
          "Lớp đang dừng nhận học sinh. Vui lòng thử lại khi giáo viên mở nhận.");
    if (existing.isPresent() && existing.get().status() != EnrollmentStatus.ACTIVE)
      throw new EnrollmentRejectedException(EnrollmentRejection.ENROLLMENT_INACTIVE);
    Enrollment created;
    if (existing.isPresent()) created = existing.get();
    else {
      target.requireCapacity(enrollments.count(target.workspaceId(), target.id()));
      created = enrollments.create(target.workspaceId(), target.id(), tenant.accountId());
      events.publish(target.workspaceId(), created, tenant.correlationId());
    }
    invitations.save(
        new ClassroomInvitation(
            invitation.id(),
            invitation.workspaceId(),
            invitation.classroomId(),
            invitation.studentId(),
            invitation.createdBy(),
            invitation.createdAt(),
            invitation.expiresAt(),
            now,
            false));
    return created;
  }

  private void requireStudent(TenantContext tenant) {
    if (!students.canJoinClassroom(tenant))
      throw new EnrollmentRejectedException(EnrollmentRejection.STUDENT_REQUIRED);
  }
}
