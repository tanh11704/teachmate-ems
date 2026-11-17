package com.ems.teachmate.subscription.domain.model;

import java.time.Instant;

public record Entitlement(
    PlanCode planCode,
    String planName,
    int version,
    Instant effectiveFrom,
    EntitlementSource source,
    PlanTerms terms) {}
