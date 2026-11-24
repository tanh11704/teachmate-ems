package com.ems.teachmate.subscription.application.port.in;

import com.ems.teachmate.subscription.domain.model.*;
import java.util.UUID;

public interface TenantEntitlementUseCase {
  void requireFeature(UUID workspaceId, FeatureCode feature);

  void requireCapacity(UUID workspaceId, QuotaCode quota, long currentlyUsed);
}
