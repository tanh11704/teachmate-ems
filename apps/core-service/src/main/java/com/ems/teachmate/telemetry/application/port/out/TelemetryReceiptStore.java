package com.ems.teachmate.telemetry.application.port.out;

import com.ems.teachmate.telemetry.domain.model.TelemetryEventType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface TelemetryReceiptStore {
  Set<UUID> claim(UUID studentId, List<Receipt> receipts, Instant receivedAt, String correlationId);

  Map<UUID, Identity> find(Set<UUID> workspaceIds, UUID studentId, Set<UUID> eventIds);

  void release(UUID workspaceId, UUID studentId, UUID eventId);

  record Identity(UUID workspaceId, UUID attemptId, TelemetryEventType type) {}

  record Receipt(UUID eventId, Identity identity, Instant occurredAt) {}
}
