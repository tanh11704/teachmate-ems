package com.ems.teachmate.events.application.port.out;

import java.time.Instant;
import java.util.UUID;

public record DomainEventTrace(
    UUID eventId,
    String eventType,
    UUID tenantId,
    UUID aggregateId,
    String correlationId,
    String status,
    int attempts,
    Instant createdAt,
    Instant publishedAt) {}
