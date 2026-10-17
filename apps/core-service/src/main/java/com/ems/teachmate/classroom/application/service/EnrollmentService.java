package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.EnrollmentUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomJoinStore;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.JoinPreview;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnrollmentService implements EnrollmentUseCase {
  private final EnrollmentStore enrollments;
  private final MembershipStore memberships;
  private final RbacStore rbac;
  private final ClassroomJoinStore joinTargets;
  private final AccountStore accounts;

  public EnrollmentService(
      EnrollmentStore enrollments,
      MembershipStore memberships,
      RbacStore rbac,
      ClassroomJoinStore joinTargets,
      AccountStore accounts) {
    this.enrollments = enrollments;
    this.memberships = memberships;
    this.rbac = rbac;
    this.joinTargets = joinTargets;
    this.accounts = accounts;
  }

  @Override
  @Transactional
  public JoinPreview preview(TenantContext tenant, String code) {
    requireStudent(tenant);
    JoinTarget target = target(code);
    validate(target, tenant.accountId());
    return new JoinPreview(target.id(), target.name(), target.subject(), target.gradeLevel());
  }

  @Override
  @Transactional
  public Enrollment join(TenantContext tenant, String code, UUID classroomId) {
    requireStudent(tenant);
    JoinTarget target = target(code);
    if (!target.id().equals(classroomId)) throw EnrollmentRejectedException.invalidCode();
    Optional<Enrollment> existing = validate(target, tenant.accountId());
    if (existing.isPresent()) return existing.get();
    // The classroom row lock serializes capacity checks and duplicate attempts.
    return enrollments.create(target.workspaceId(), target.id(), tenant.accountId());
  }

  private void requireStudent(TenantContext tenant) {
    if (accounts
            .findById(tenant.accountId())
            .filter(account -> account.status() == AccountStatus.ACTIVE)
            .isEmpty()
        || !memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "STUDENT")
        || !rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "OWN_PROGRESS_READ"))
      throw new EnrollmentRejectedException(
          "CLASSROOM_JOIN_FORBIDDEN", "Bạn cần tư cách học sinh đang hoạt động để tham gia lớp.");
  }

  private JoinTarget target(String code) {
    if (code == null || !code.matches("[A-Z2-9]{8}"))
      throw EnrollmentRejectedException.invalidCode();
    return joinTargets.lockByCode(code).orElseThrow(EnrollmentRejectedException::invalidCode);
  }

  private Optional<Enrollment> validate(JoinTarget target, UUID studentId) {
    if (memberships.hasSuspendedMembership(studentId, target.workspaceId()))
      throw new EnrollmentRejectedException(
          "CLASSROOM_JOIN_FORBIDDEN", "Tư cách thành viên của bạn tại lớp học này đã bị đình chỉ.");
    target.requireOpen(Instant.now());
    target.requireConsent(
        !target.consentRequired() || joinTargets.hasConsent(target.workspaceId(), studentId));
    Optional<Enrollment> existing = enrollments.find(target.workspaceId(), target.id(), studentId);
    if (existing.isEmpty() && target.capacity() != null) {
      target.requireCapacity(enrollments.count(target.workspaceId(), target.id()));
    }
    return existing;
  }
}
