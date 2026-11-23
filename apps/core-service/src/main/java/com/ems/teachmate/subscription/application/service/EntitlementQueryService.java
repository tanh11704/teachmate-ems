package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.subscription.application.port.in.EntitlementQueryUseCase;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAccessDeniedException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionNotApplicableException;
import com.ems.teachmate.subscription.domain.model.Entitlement;
import com.ems.teachmate.subscription.domain.model.EntitlementSource;
import com.ems.teachmate.subscription.domain.model.Plan;
import com.ems.teachmate.subscription.domain.model.PlanVersion;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class EntitlementQueryService implements EntitlementQueryUseCase {
  private final AccountLookupUseCase accounts;
  private final PlanStore plans;
  private final Clock clock;
  private final SubscriptionStore subscriptions;

  public EntitlementQueryService(
      AccountLookupUseCase accounts,
      PlanStore plans,
      Clock clock,
      SubscriptionStore subscriptions) {
    this.accounts = accounts;
    this.plans = plans;
    this.clock = clock;
    this.subscriptions = subscriptions;
  }

  @Override
  public Entitlement current(TenantContext tenant) {
    if (!accounts.hasEffectivePermission(
        tenant.accountId(), tenant.tenantId(), "SUBSCRIPTION_READ"))
      throw new SubscriptionAccessDeniedException();
    SubscriberKind kind =
        switch (accounts
            .workspaceType(tenant.tenantId())
            .orElseThrow(SubscriptionNotApplicableException::new)) {
          case PERSONAL -> SubscriberKind.PERSONAL;
          case ORGANIZATION -> SubscriberKind.ORGANIZATION;
          default -> throw new SubscriptionNotApplicableException();
        };
    Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    Subscription open = subscriptions.findOpenByWorkspace(tenant.tenantId()).orElse(null);
    boolean subscribed = open != null && open.effectiveStatusAt(now).grantsPlan();
    Plan plan =
        subscribed
            ? plans
                .findById(open.planId())
                .orElseThrow(() -> new IllegalStateException("Thiếu gói đăng ký."))
            : plans
                .findDefault(kind)
                .orElseThrow(() -> new IllegalStateException("Thiếu gói mặc định."));
    PlanVersion version =
        plan.effectiveVersionAt(now)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        subscribed
                            ? "Gói đăng ký chưa có phiên bản hiệu lực."
                            : "Gói mặc định chưa có phiên bản hiệu lực."));
    return new Entitlement(
        plan.code(),
        plan.name(),
        version.version(),
        version.effectiveFrom(),
        subscribed ? EntitlementSource.SUBSCRIPTION : EntitlementSource.DEFAULT_PLAN,
        version.terms(),
        open == null
            ? null
            : new Entitlement.SubscriptionSummary(
                open.status(), open.effectiveStatusAt(now), open.term().endsAt()));
  }
}
