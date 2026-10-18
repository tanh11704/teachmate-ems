package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.StudentAccessUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StudentAccessService implements StudentAccessUseCase {
  private final AccountStore accounts;
  private final MembershipStore memberships;
  private final RbacStore permissions;

  public boolean canJoinClassroom(TenantContext tenant) {
    return accounts
            .findById(tenant.accountId())
            .filter(a -> a.status() == AccountStatus.ACTIVE)
            .isPresent()
        && memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "STUDENT")
        && permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_JOIN");
  }

  public boolean canRestoreClassroomEnrollment(UUID studentId) {
    return accounts.findById(studentId).filter(a -> a.status() == AccountStatus.ACTIVE).isPresent()
        && memberships.findActiveByAccountId(studentId).stream()
            .filter(m -> "STUDENT".equals(m.role()))
            .anyMatch(
                m ->
                    permissions.hasEffectivePermission(
                        studentId, m.workspaceId(), "CLASSROOM_JOIN"));
  }

  public boolean isSuspended(UUID studentId, UUID workspaceId) {
    return memberships.hasSuspendedMembership(studentId, workspaceId);
  }
}
