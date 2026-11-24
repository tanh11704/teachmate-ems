package com.ems.teachmate.subscription.application.query;

import com.ems.teachmate.subscription.domain.model.PlanAudience;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import java.util.Set;

public record PlanSummaryView(
    String code,
    String name,
    PlanAudience audience,
    Integer currentVersion,
    int latestVersion,
    Set<SubscriberKind> defaultFor) {
  public PlanSummaryView {
    defaultFor = Set.copyOf(defaultFor);
  }
}
