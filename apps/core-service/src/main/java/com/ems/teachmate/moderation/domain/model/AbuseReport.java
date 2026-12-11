package com.ems.teachmate.moderation.domain.model;

import java.time.Instant;
import java.util.UUID;

public record AbuseReport(
    UUID id,
    UUID caseId,
    UUID reporterId,
    ReportCategory category,
    String description,
    Instant createdAt) {}
