package com.ems.teachmate.featureflag.application.query;

import com.ems.teachmate.featureflag.domain.model.FeatureFlagChangeType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record FlagChangeView(
    UUID id,
    UUID actorAccountId,
    FeatureFlagChangeType changeType,
    String flagKey,
    Map<String, Object> previousValue,
    Map<String, Object> newValue,
    com.ems.teachmate.featureflag.domain.model.FlagEnvironment environment,
    UUID tenantId,
    String reason,
    Instant changedAt) {}
