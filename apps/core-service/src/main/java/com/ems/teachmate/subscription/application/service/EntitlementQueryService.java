package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.subscription.application.port.in.EntitlementQueryUseCase;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.domain.exception.*;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class EntitlementQueryService implements EntitlementQueryUseCase {
  private final AccountLookupUseCase accounts;
  private final PlanStore plans;
  private final Clock clock;

  public EntitlementQueryService(AccountLookupUseCase accounts, PlanStore plans, Clock clock) {
    this.accounts = accounts;
    this.plans = plans;
    this.clock = clock;
  }

  @Override
  public Entitlement current(TenantContext tenant) {
    boolean allowed =
        List.of("TEACHER", "ORG_OWNER", "ORG_MANAGER", "SYSTEM_ADMIN").stream()
            .anyMatch(
                role ->
                    accounts.hasActiveRoleAndPermission(
                        tenant.accountId(), tenant.tenantId(), role, "SUBSCRIPTION_READ"));
    if (!allowed) throw new SubscriptionAccessDeniedException();
    SubscriberKind kind =
        switch (accounts
            .workspaceType(tenant.tenantId())
            .orElseThrow(SubscriptionNotApplicableException::new)) {
          case PERSONAL -> SubscriberKind.PERSONAL;
          case ORGANIZATION -> SubscriberKind.ORGANIZATION;
          default -> throw new SubscriptionNotApplicableException();
        };
    Plan plan =
        plans.findDefault(kind).orElseThrow(() -> new IllegalStateException("Thiếu gói mặc định."));
    PlanVersion version =
        plan.effectiveVersionAt(clock.instant().truncatedTo(ChronoUnit.MICROS))
            .orElseThrow(
                () -> new IllegalStateException("Gói mặc định chưa có phiên bản hiệu lực."));
    return new Entitlement(
        plan.code(),
        plan.name(),
        version.version(),
        version.effectiveFrom(),
        EntitlementSource.DEFAULT_PLAN,
        version.terms());
  }
}
