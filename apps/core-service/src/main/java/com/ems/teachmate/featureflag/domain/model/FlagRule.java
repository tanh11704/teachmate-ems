package com.ems.teachmate.featureflag.domain.model;

import java.time.Instant;
import java.util.UUID;

public record FlagRule(
    FlagEnvironment environment,
    UUID tenantId,
    boolean enabled,
    UUID updatedBy,
    Instant updatedAt) {}
