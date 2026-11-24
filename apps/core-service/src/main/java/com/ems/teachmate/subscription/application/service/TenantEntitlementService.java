package com.ems.teachmate.subscription.application.service;

import com.ems.teachmate.subscription.application.port.in.TenantEntitlementUseCase;
import com.ems.teachmate.subscription.domain.exception.*;
import com.ems.teachmate.subscription.domain.model.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TenantEntitlementService implements TenantEntitlementUseCase {
  private final EntitlementResolver resolver;

  public void requireFeature(UUID workspaceId, FeatureCode feature) {
    Entitlement entitlement = resolver.resolve(workspaceId);
    if (!entitlement.terms().grants(feature))
      throw new PlanFeatureNotIncludedException(entitlement.planName(), feature);
  }

  public void requireCapacity(UUID workspaceId, QuotaCode quota, long currentlyUsed) {
    Entitlement entitlement = resolver.resolve(workspaceId);
    QuotaLimit limit = entitlement.terms().limitOf(quota);
    if (!limit.allows(currentlyUsed))
      throw new PlanQuotaReachedException(
          entitlement.planName(), quota, limit.limit(), currentlyUsed);
  }
}
