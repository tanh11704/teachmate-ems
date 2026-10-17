package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.port.in.EnrollmentUseCase;
import com.ems.teachmate.classroom.application.port.out.EnrollmentStore;
import com.ems.teachmate.classroom.application.query.EnrollmentView;
import com.ems.teachmate.classroom.application.query.JoinPreview;
import com.ems.teachmate.classroom.domain.exception.EnrollmentRejectedException;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.JoinTarget;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EnrollmentService implements EnrollmentUseCase {
  private final EnrollmentStore enrollments;
  private final MembershipStore memberships;
  private final RbacStore rbac;
  private final ClassroomUseCase classrooms;
  private final AccountStore accounts;

  public EnrollmentService(
      EnrollmentStore enrollments,
      MembershipStore memberships,
      RbacStore rbac,
      ClassroomUseCase classrooms,
      AccountStore accounts) {
    this.enrollments = enrollments;
    this.memberships = memberships;
    this.rbac = rbac;
    this.classrooms = classrooms;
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
    if (!target.id().equals(classroomId)) throw invalidCode();
    validate(target, tenant.accountId());
    Optional<Enrollment> existing =
        enrollments.find(target.workspaceId(), target.id(), tenant.accountId());
    if (existing.isPresent()) return existing.get();
    // The classroom row lock serializes capacity checks and duplicate attempts.
    return enrollments.create(target.workspaceId(), target.id(), tenant.accountId());
  }

  @Override
  @Transactional(readOnly = true)
  public List<EnrollmentView> roster(TenantContext tenant, UUID classroomId) {
    classrooms.get(tenant, classroomId);
    return enrollments.roster(tenant.tenantId(), classroomId).stream()
        .map(
            item ->
                new EnrollmentView(
                    item.id(),
                    item.classroomId(),
                    item.studentId(),
                    accounts
                        .findById(item.studentId())
                        .map(account -> account.email())
                        .orElse("Học sinh"),
                    item.status(),
                    item.joinedAt()))
        .toList();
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
    if (code == null || !code.matches("[A-Z2-9]{8}")) throw invalidCode();
    return enrollments.lockByCode(code).orElseThrow(this::invalidCode);
  }

  private EnrollmentRejectedException invalidCode() {
    return new EnrollmentRejectedException(
        "CLASSROOM_JOIN_CODE_INVALID", "Mã tham gia không hợp lệ hoặc đã hết hạn.");
  }

  private void validate(JoinTarget target, UUID studentId) {
    if (memberships.hasSuspendedMembership(studentId, target.workspaceId()))
      throw new EnrollmentRejectedException(
          "CLASSROOM_JOIN_FORBIDDEN", "Tư cách thành viên của bạn tại lớp học này đã bị đình chỉ.");
    if (target.status() == ClassroomStatus.ARCHIVED)
      throw new EnrollmentRejectedException(
          "CLASSROOM_ARCHIVED", "Lớp học đã được lưu trữ, không thể tham gia.");
    if (target.joinCodeExpiresAt() != null && !target.joinCodeExpiresAt().isAfter(Instant.now()))
      throw invalidCode();
    if (target.consentRequired() && !enrollments.hasConsent(target.workspaceId(), studentId))
      throw new EnrollmentRejectedException(
          "CLASSROOM_CONSENT_REQUIRED",
          "Cần có sự đồng ý hợp lệ trước khi tham gia lớp. Vui lòng liên hệ người giám hộ.");
    if (enrollments.find(target.workspaceId(), target.id(), studentId).isEmpty()
        && target.capacity() != null
        && enrollments.count(target.workspaceId(), target.id()) >= target.capacity())
      throw new EnrollmentRejectedException("CLASSROOM_FULL", "Lớp học đã đủ số lượng học sinh.");
  }
}
