package com.ems.teachmate.subscription.application.query;

import com.ems.teachmate.subscription.domain.model.PlanChangeType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record PlanChangeView(
    UUID id,
    UUID actorAccountId,
    PlanChangeType changeType,
    String planCode,
    Map<String, Object> previousValue,
    Map<String, Object> newValue,
    Instant changedAt) {}
