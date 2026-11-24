package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.subscription.application.port.in.EntitlementQueryUseCase;
import com.ems.teachmate.subscription.application.port.out.QuotaUsageReader;
import com.ems.teachmate.subscription.application.query.EntitlementUsageView;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAccessDeniedException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EntitlementQueryService implements EntitlementQueryUseCase {
  private final AccountLookupUseCase accounts;
  private final EntitlementResolver resolver;
  private final QuotaUsageReader usage;
  private final Clock clock;

  public EntitlementUsageView current(TenantContext tenant) {
    if (!accounts.hasEffectivePermission(
        tenant.accountId(), tenant.tenantId(), "SUBSCRIPTION_READ"))
      throw new SubscriptionAccessDeniedException();
    return new EntitlementUsageView(
        resolver.resolve(tenant.tenantId()), usage.usage(tenant.tenantId()), clock.instant());
  }
}
