package com.ems.teachmate.assessment.domain.model;

import java.time.Instant;
import java.util.UUID;

public record AssessmentAccommodationRevision(
    UUID id,
    int previousExtraTimeSeconds,
    int extraTimeSeconds,
    String reason,
    UUID configuredBy,
    Instant configuredAt) {}
