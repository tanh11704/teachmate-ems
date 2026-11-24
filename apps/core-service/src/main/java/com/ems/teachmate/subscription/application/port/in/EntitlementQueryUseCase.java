package com.ems.teachmate.subscription.application.port.in;

import com.ems.teachmate.subscription.application.query.EntitlementUsageView;
import com.ems.teachmate.tenancy.domain.TenantContext;

public interface EntitlementQueryUseCase {
  EntitlementUsageView current(TenantContext tenant);
}
