package com.ems.teachmate.subscription.application.port.out;

import com.ems.teachmate.subscription.application.query.SubscriptionChangeView;
import com.ems.teachmate.subscription.domain.model.SubscriptionTransition;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface SubscriptionChangeLog {
  void record(
      UUID subscriptionId,
      UUID workspaceId,
      UUID actor,
      SubscriptionTransition transition,
      Map<String, Object> previous,
      Map<String, Object> next);

  List<SubscriptionChangeView> findBySubscription(UUID subscriptionId);
}
