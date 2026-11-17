package com.ems.teachmate.subscription.application.port.in;

import com.ems.teachmate.subscription.domain.model.Entitlement;
import com.ems.teachmate.tenancy.domain.TenantContext;

public interface EntitlementQueryUseCase {
  Entitlement current(TenantContext tenant);
}
