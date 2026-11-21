package com.ems.teachmate.subscription.application.query;

import com.ems.teachmate.subscription.domain.model.SubscriptionChangeType;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record SubscriptionChangeView(
    UUID id,
    UUID actorAccountId,
    SubscriptionChangeType changeType,
    SubscriptionStatus fromStatus,
    SubscriptionStatus toStatus,
    String reason,
    Map<String, Object> previousValue,
    Map<String, Object> newValue,
    Instant changedAt) {}
