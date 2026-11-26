package com.ems.teachmate.audit.application.query;

import java.time.Instant;
import java.util.UUID;

public record AuditTimelineCursor(Instant occurredAt, UUID id) {
  public AuditTimelineCursor {
    if (occurredAt == null || id == null)
      throw new IllegalArgumentException("Con trỏ audit không hợp lệ.");
  }
}
