package com.ems.teachmate.telemetry.domain.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public record TelemetryEvent(
    UUID eventId,
    TelemetryEventType type,
    int schemaVersion,
    UUID attemptId,
    UUID questionId,
    Instant occurredAt,
    Map<String, Object> payload) {
  public TelemetryEvent {
    // answer.selected can carry an explicit null.
    payload = Collections.unmodifiableMap(new LinkedHashMap<>(payload));
  }
}
