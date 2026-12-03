package com.ems.teachmate.audit.application.service;

import com.ems.teachmate.audit.application.exception.AuditExportTooLargeException;
import com.ems.teachmate.audit.application.exception.InvalidAuditQueryException;
import com.ems.teachmate.audit.application.port.in.AuditTrailQueryUseCase;
import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.query.AuditTimelineCursor;
import com.ems.teachmate.audit.application.query.AuditTimelineItem;
import com.ems.teachmate.audit.application.query.AuditTimelineItem.Change;
import com.ems.teachmate.audit.application.query.AuditTimelineItem.Event;
import com.ems.teachmate.audit.application.query.AuditTimelinePage;
import com.ems.teachmate.audit.application.query.AuditTimelineQuery;
import com.ems.teachmate.audit.application.query.AuditTrailFilter;
import com.ems.teachmate.events.application.port.out.DomainEventTraceQuery;
import com.ems.teachmate.events.application.port.out.DomainEventTraceReader;
import com.ems.teachmate.identity.application.port.in.PlatformAdministrationUseCase;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditTrailQueryService implements AuditTrailQueryUseCase {
  private static final int MAX_EXPORT_ROWS = 10_000;
  private static final Comparator<AuditTimelineItem> ORDER =
      Comparator.comparing(AuditTimelineItem::occurredAt)
          .thenComparing(AuditTimelineItem::id, AuditTrailQueryService::compareUuid)
          .reversed();

  private final AuditEntryStore store;
  private final DomainEventTraceReader reader;
  private final PlatformAdministrationUseCase identity;
  private final Clock clock;

  public AuditTrailQueryService(
      AuditEntryStore store,
      DomainEventTraceReader reader,
      PlatformAdministrationUseCase identity,
      Clock clock) {
    this.store = store;
    this.reader = reader;
    this.identity = identity;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public AuditTimelinePage timeline(AuditTimelineQuery query) {
    identity.requirePlatformAdmin(query.requesterId());
    int limit = query.limit();
    if (limit < 1 || limit > 100) throw new InvalidAuditQueryException("limit");
    AuditTrailFilter filter = filter(query);
    List<Change> changes = changes(filter, query.cursor(), limit + 1);
    List<Event> events = events(filter, query.cursor(), limit + 1);
    List<AuditTimelineItem> items = merge(changes, events, limit);
    AuditTimelineCursor next = null;
    if (changes.size() + events.size() > limit) {
      AuditTimelineItem last = items.getLast();
      next = new AuditTimelineCursor(last.occurredAt(), last.id());
    }
    Set<UUID> actors = new HashSet<>();
    for (AuditTimelineItem item : items) {
      if (item instanceof Change change) actors.add(change.record().actorId());
    }
    if (!actors.isEmpty()) {
      Map<UUID, String> emails = identity.accountEmails(query.requesterId(), actors);
      items.replaceAll(
          item ->
              item instanceof Change change
                  ? new Change(change.record(), emails.get(change.record().actorId()))
                  : item);
    }
    return new AuditTimelinePage(items, next);
  }

  @Override
  @Transactional(readOnly = true)
  public List<AuditTimelineItem> export(AuditTimelineQuery query) {
    identity.requirePlatformAdmin(query.requesterId());
    AuditTrailFilter filter = filter(query);
    int fetchLimit = MAX_EXPORT_ROWS + 1;
    List<AuditTimelineItem> items =
        merge(changes(filter, null, fetchLimit), events(filter, null, fetchLimit), fetchLimit);
    if (items.size() > MAX_EXPORT_ROWS) throw new AuditExportTooLargeException();
    return items;
  }

  private AuditTrailFilter filter(AuditTimelineQuery query) {
    return AuditTrailFilter.of(
        query.correlationId(),
        query.targetId(),
        query.tenantId(),
        query.actorId(),
        query.from(),
        query.to(),
        clock.instant());
  }

  private List<Change> changes(AuditTrailFilter filter, AuditTimelineCursor cursor, int limit) {
    return store.find(filter, cursor, limit).stream()
        .map(record -> new Change(record, null))
        .toList();
  }

  private List<Event> events(AuditTrailFilter filter, AuditTimelineCursor cursor, int limit) {
    if (filter.actorId() != null) return List.of();
    UUID aggregateId;
    try {
      aggregateId = filter.targetId() == null ? null : UUID.fromString(filter.targetId());
    } catch (IllegalArgumentException invalidTarget) {
      return List.of();
    }
    return reader
        .find(
            new DomainEventTraceQuery(
                filter.correlationId(),
                aggregateId,
                filter.tenantId(),
                filter.from(),
                filter.to(),
                cursor == null ? null : cursor.occurredAt(),
                cursor == null ? null : cursor.id(),
                limit))
        .stream()
        .map(Event::new)
        .toList();
  }

  private List<AuditTimelineItem> merge(List<Change> changes, List<Event> events, int limit) {
    List<AuditTimelineItem> items = new ArrayList<>(limit);
    int c = 0;
    int e = 0;
    while (items.size() < limit && (c < changes.size() || e < events.size())) {
      if (e == events.size()
          || (c < changes.size() && ORDER.compare(changes.get(c), events.get(e)) <= 0)) {
        items.add(changes.get(c++));
      } else {
        items.add(events.get(e++));
      }
    }
    return items;
  }

  private static int compareUuid(UUID left, UUID right) {
    int high = Long.compareUnsigned(left.getMostSignificantBits(), right.getMostSignificantBits());
    return high != 0
        ? high
        : Long.compareUnsigned(left.getLeastSignificantBits(), right.getLeastSignificantBits());
  }
}
