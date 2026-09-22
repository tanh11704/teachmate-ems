package com.ems.teachmate.events;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record DomainEventEnvelope(
    UUID eventId,
    String eventType,
    int schemaVersion,
    UUID tenantId,
    UUID aggregateId,
    Instant occurredAt,
    Instant receivedAt,
    String correlationId,
    UUID causationId,
    String producer,
    Map<String, Object> payload) {}
