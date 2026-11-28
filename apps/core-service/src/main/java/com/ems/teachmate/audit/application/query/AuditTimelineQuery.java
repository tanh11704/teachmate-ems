package com.ems.teachmate.audit.application.query;

import java.time.Instant;
import java.util.UUID;

public record AuditTimelineQuery(
    UUID requesterId,
    String correlationId,
    String targetId,
    UUID tenantId,
    UUID actorId,
    Instant from,
    Instant to,
    AuditTimelineCursor cursor,
    int limit) {}
