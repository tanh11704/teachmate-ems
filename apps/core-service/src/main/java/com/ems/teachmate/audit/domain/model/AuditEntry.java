package com.ems.teachmate.audit.domain.model;

import com.ems.teachmate.audit.domain.exception.InvalidAuditEntryException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public record AuditEntry(
    UUID id,
    Instant occurredAt,
    AuditSource source,
    AuditAction action,
    UUID actorId,
    UUID tenantId,
    AuditTarget target,
    String correlationId,
    String reason,
    Map<String, Object> previous,
    Map<String, Object> next) {
  public AuditEntry {
    require(id, "id");
    require(occurredAt, "occurredAt");
    require(source, "source");
    require(action, "action");
    require(actorId, "actorId");
    require(target, "target");
    require(correlationId, "correlationId");
    require(next, "next");
    occurredAt = occurredAt.truncatedTo(ChronoUnit.MICROS);
    if (!correlationId.matches("[A-Za-z0-9._-]{1,128}")) {
      throw new InvalidAuditEntryException("correlationId");
    }
    if (reason != null) {
      reason = reason.strip();
      if (reason.isEmpty() || reason.length() > 500) {
        throw new InvalidAuditEntryException("reason");
      }
    }
    rejectSecrets(previous);
    rejectSecrets(next);
    previous = previous == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(previous));
    next = Collections.unmodifiableMap(new LinkedHashMap<>(next));
  }

  private static void require(Object value, String field) {
    if (value == null) throw new InvalidAuditEntryException(field);
  }

  private static void rejectSecrets(Object value) {
    if (value instanceof Map<?, ?> map) {
      for (Map.Entry<?, ?> entry : map.entrySet()) {
        if (entry.getKey() instanceof String key) {
          String normalized = key.toLowerCase(Locale.ROOT);
          if (normalized.contains("password")
              || normalized.contains("token")
              || normalized.contains("secret")
              || normalized.contains("hash")) {
            throw new InvalidAuditEntryException("changes");
          }
        }
        rejectSecrets(entry.getValue());
      }
    } else if (value instanceof List<?> list) {
      for (Object item : list) rejectSecrets(item);
    }
  }
}
