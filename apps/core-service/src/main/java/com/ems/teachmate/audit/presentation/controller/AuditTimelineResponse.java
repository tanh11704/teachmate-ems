package com.ems.teachmate.audit.presentation.controller;

import com.ems.teachmate.audit.application.query.AuditTimelineItem;
import com.ems.teachmate.audit.application.query.AuditTimelinePage;
import com.ems.teachmate.audit.application.query.AuditTrailRecord;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.events.application.port.out.DomainEventTrace;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AuditTimelineResponse(List<Item> items, String nextCursor, boolean hasMore) {
  static AuditTimelineResponse from(AuditTimelinePage page, String nextCursor) {
    return new AuditTimelineResponse(
        page.items().stream().map(AuditTimelineResponse::item).toList(),
        nextCursor,
        page.next() != null);
  }

  private static Item item(AuditTimelineItem item) {
    return switch (item) {
      case AuditTimelineItem.Change change -> {
        AuditTrailRecord row = change.record();
        yield new Item(
            "ACTION",
            row.id(),
            row.occurredAt(),
            row.correlationId(),
            row.tenantId(),
            new Action(
                row.source(),
                row.action(),
                new Actor(row.actorId(), change.actorEmail()),
                row.targetType(),
                row.targetId(),
                row.reason(),
                row.previous(),
                row.next()),
            null);
      }
      case AuditTimelineItem.Event event -> {
        DomainEventTrace row = event.trace();
        yield new Item(
            "EVENT",
            row.eventId(),
            row.createdAt(),
            row.correlationId(),
            row.tenantId(),
            null,
            new Event(
                row.eventType(),
                row.aggregateId(),
                row.status(),
                row.attempts(),
                row.publishedAt()));
      }
    };
  }

  public record Item(
      String kind,
      UUID id,
      Instant occurredAt,
      String correlationId,
      UUID tenantId,
      Action action,
      Event event) {}

  public record Action(
      AuditSource source,
      String action,
      Actor actor,
      String targetType,
      String targetId,
      String reason,
      Map<String, Object> previous,
      Map<String, Object> next) {}

  public record Actor(UUID id, String email) {}

  public record Event(
      String eventType,
      UUID aggregateId,
      String deliveryStatus,
      int attempts,
      Instant publishedAt) {}
}
