package com.ems.teachmate.audit.application.query;

import com.ems.teachmate.events.application.port.out.DomainEventTrace;
import java.time.Instant;
import java.util.UUID;

public sealed interface AuditTimelineItem {
  Instant occurredAt();

  UUID id();

  record Change(AuditTrailRecord record, String actorEmail) implements AuditTimelineItem {
    @Override
    public Instant occurredAt() {
      return record.occurredAt();
    }

    @Override
    public UUID id() {
      return record.id();
    }
  }

  record Event(DomainEventTrace trace) implements AuditTimelineItem {
    @Override
    public Instant occurredAt() {
      return trace.createdAt();
    }

    @Override
    public UUID id() {
      return trace.eventId();
    }
  }
}
