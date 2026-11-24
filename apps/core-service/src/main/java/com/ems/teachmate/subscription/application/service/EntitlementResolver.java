package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.domain.exception.*;
import com.ems.teachmate.subscription.domain.model.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EntitlementResolver {
  private final AccountLookupUseCase accounts;
  private final PlanStore plans;
  private final Clock clock;
  private final SubscriptionStore subscriptions;

  public Entitlement resolve(UUID workspaceId) {
    SubscriberKind kind =
        switch (accounts
            .workspaceType(workspaceId)
            .orElseThrow(SubscriptionNotApplicableException::new)) {
          case PERSONAL -> SubscriberKind.PERSONAL;
          case ORGANIZATION -> SubscriberKind.ORGANIZATION;
          default -> throw new SubscriptionNotApplicableException();
        };
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    Subscription open = subscriptions.findOpenByWorkspace(workspaceId).orElse(null);
    boolean subscribed = open != null && open.effectiveStatusAt(now).grantsPlan();
    Plan plan =
        (subscribed ? plans.findById(open.planId()) : plans.findDefault(kind))
            .orElseThrow(EntitlementUnavailableException::new);
    PlanVersion version =
        plan.effectiveVersionAt(now).orElseThrow(EntitlementUnavailableException::new);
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
