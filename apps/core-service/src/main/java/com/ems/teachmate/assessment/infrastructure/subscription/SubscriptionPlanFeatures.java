package com.ems.teachmate.assessment.infrastructure.subscription;

import com.ems.teachmate.assessment.application.port.out.PlanFeatures;
import com.ems.teachmate.subscription.application.port.in.TenantEntitlementUseCase;
import com.ems.teachmate.subscription.domain.model.FeatureCode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component("assessmentSubscriptionPlanFeatures")
@RequiredArgsConstructor
public class SubscriptionPlanFeatures implements PlanFeatures {
  private final TenantEntitlementUseCase entitlements;

  public void requireIncluded(UUID workspaceId) {
    entitlements.requireFeature(workspaceId, FeatureCode.ASSESSMENT_BLUEPRINT);
  }
}
