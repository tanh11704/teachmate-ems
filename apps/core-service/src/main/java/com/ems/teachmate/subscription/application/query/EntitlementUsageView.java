package com.ems.teachmate.subscription.application.query;

import com.ems.teachmate.subscription.domain.model.*;
import java.time.Instant;
import java.util.Map;

public record EntitlementUsageView(
    Entitlement entitlement, Map<QuotaCode, Long> usage, Instant measuredAt) {
  public EntitlementUsageView {
    usage = Map.copyOf(usage);
  }
}
