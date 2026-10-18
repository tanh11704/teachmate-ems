package com.ems.teachmate.assessment.infrastructure.identity;

import com.ems.teachmate.assessment.application.port.out.WorkspacePermissions;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class RbacWorkspacePermissions implements WorkspacePermissions {
  private final RbacStore rbac;

  @Override
  public boolean has(TenantContext tenant, String permission) {
    return rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission);
  }
}
