package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import org.springframework.stereotype.Component;

@Component
public class AssessmentAuthorization {
  private final MembershipStore memberships;
  private final RbacStore rbac;

  public AssessmentAuthorization(MembershipStore memberships, RbacStore rbac) {
    this.memberships = memberships;
    this.rbac = rbac;
  }

  public void requireRead(TenantContext tenant) {
    require(tenant, "ASSESSMENT_READ");
  }

  public void requireManage(TenantContext tenant) {
    require(tenant, "ASSESSMENT_MANAGE");
  }

  private void require(TenantContext tenant, String permission) {
    boolean teacher =
        memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER")
            || memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_OWNER")
            || memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_MANAGER");
    if (!teacher || !rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED,
          null,
          "Không có quyền cấu hình bài đánh giá.");
  }
}
