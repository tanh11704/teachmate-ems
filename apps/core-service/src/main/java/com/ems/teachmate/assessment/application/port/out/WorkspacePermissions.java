package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.tenancy.domain.TenantContext;

public interface WorkspacePermissions {
  boolean has(TenantContext tenant, String permission);
}
