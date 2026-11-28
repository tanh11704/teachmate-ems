package com.ems.teachmate.audit.application.query;

import com.ems.teachmate.audit.application.exception.InvalidAuditQueryException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

public record AuditTrailFilter(
    String correlationId, String targetId, UUID tenantId, UUID actorId, Instant from, Instant to) {
  private static final Pattern CORRELATION_ID = Pattern.compile("[A-Za-z0-9._-]{1,128}");

  public AuditTrailFilter {
    correlationId = blankToNull(correlationId);
    targetId = blankToNull(targetId);
    if (correlationId == null && targetId == null && tenantId == null)
      throw new InvalidAuditQueryException("filter");
    if (correlationId != null && !CORRELATION_ID.matcher(correlationId).matches())
      throw new InvalidAuditQueryException("correlationId");
    if (targetId != null
        && (targetId.length() > 64
            || targetId
                .codePoints()
                .anyMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))))
      throw new InvalidAuditQueryException("targetId");
    if (targetId != null) {
      try {
        targetId = UUID.fromString(targetId).toString();
      } catch (IllegalArgumentException ignored) {
        // Business keys such as role codes are queried exactly as stored.
      }
    }
    if (from == null || to == null || !from.isBefore(to))
      throw new InvalidAuditQueryException("from");
    if (Duration.between(from, to).compareTo(Duration.ofDays(90)) > 0)
      throw new InvalidAuditQueryException("to");
  }

  public static AuditTrailFilter of(
      String correlationId,
      String targetId,
      UUID tenantId,
      UUID actorId,
      Instant from,
      Instant to,
      Instant now) {
    Instant end = to == null ? now : to;
    return new AuditTrailFilter(
        correlationId,
        targetId,
        tenantId,
        actorId,
        from == null ? end.minus(Duration.ofDays(7)) : from,
        end);
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }
}
