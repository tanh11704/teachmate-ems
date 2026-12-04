package com.ems.teachmate.events.application.port.out;

import java.time.Instant;
import java.util.UUID;

public record DomainEventTraceQuery(
    String correlationId,
    UUID aggregateId,
    UUID tenantId,
    Instant from,
    Instant to,
    Instant cursorAt,
    UUID cursorId,
    int limit) {
  public DomainEventTraceQuery {
    if ((correlationId == null || correlationId.isBlank())
        && aggregateId == null
        && tenantId == null) throw new IllegalArgumentException("Cần ít nhất một khóa truy vết.");
    if (from == null || to == null || !from.isBefore(to))
      throw new IllegalArgumentException("Khoảng thời gian truy vết không hợp lệ.");
    if ((cursorAt == null) != (cursorId == null))
      throw new IllegalArgumentException("Con trỏ truy vết không đầy đủ.");
    if (limit < 1) throw new IllegalArgumentException("Giới hạn phải lớn hơn 0.");
    if (correlationId != null && correlationId.isBlank()) correlationId = null;
  }
}
