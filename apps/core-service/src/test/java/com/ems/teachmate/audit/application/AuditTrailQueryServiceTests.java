package com.ems.teachmate.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.audit.application.exception.AuditExportTooLargeException;
import com.ems.teachmate.audit.application.exception.InvalidAuditQueryException;
import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.query.AuditTimelineCursor;
import com.ems.teachmate.audit.application.query.AuditTimelineItem;
import com.ems.teachmate.audit.application.query.AuditTimelinePage;
import com.ems.teachmate.audit.application.query.AuditTimelineQuery;
import com.ems.teachmate.audit.application.query.AuditTrailFilter;
import com.ems.teachmate.audit.application.query.AuditTrailRecord;
import com.ems.teachmate.audit.application.service.AuditTrailQueryService;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.events.application.port.out.DomainEventTrace;
import com.ems.teachmate.events.application.port.out.DomainEventTraceQuery;
import com.ems.teachmate.events.application.port.out.DomainEventTraceReader;
import com.ems.teachmate.identity.application.port.in.PlatformAdministrationUseCase;
import com.ems.teachmate.identity.domain.exception.PlatformAdminAccessDeniedException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class AuditTrailQueryServiceTests {
  private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
  private static final Instant FROM = NOW.minus(Duration.ofDays(7));
  private static final String CORRELATION = "test-ref";
  private final UUID requester = UUID.randomUUID();
  private final UUID tenant = UUID.randomUUID();
  private final UUID actor = UUID.randomUUID();
  private final AuditEntryStore store = mock(AuditEntryStore.class);
  private final DomainEventTraceReader reader = mock(DomainEventTraceReader.class);
  private final PlatformAdministrationUseCase identity = mock(PlatformAdministrationUseCase.class);
  private final AuditTrailQueryService service =
      new AuditTrailQueryService(store, reader, identity, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void deniesBeforeValidationAndAllReads() {
    doThrow(new PlatformAdminAccessDeniedException())
        .when(identity)
        .requirePlatformAdmin(requester);
    assertThatThrownBy(() -> service.timeline(query(null, null, null, 0)))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    verify(identity).requirePlatformAdmin(requester);
    verifyNoMoreInteractions(identity);
    verifyNoInteractions(store, reader);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 101})
  void rejectsInvalidLimits(int limit) {
    assertThatThrownBy(() -> service.timeline(query(null, null, null, limit)))
        .isInstanceOfSatisfying(
            InvalidAuditQueryException.class,
            error -> assertThat(error.field()).isEqualTo("limit"));
    verify(identity).requirePlatformAdmin(requester);
    verifyNoMoreInteractions(identity);
    verifyNoInteractions(store, reader);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 100})
  void acceptsBoundaryLimitsAndPassesCursorAndDefaultWindowToBothSources(int limit) {
    UUID target = UUID.randomUUID();
    AuditTimelineCursor cursor = new AuditTimelineCursor(NOW.minusSeconds(1), UUID.randomUUID());
    AuditTimelinePage page = service.timeline(query(target.toString(), null, cursor, limit));
    assertThat(page.items()).isEmpty();
    assertThat(page.next()).isNull();
    ArgumentCaptor<AuditTrailFilter> filter = ArgumentCaptor.forClass(AuditTrailFilter.class);
    InOrder order = inOrder(identity, store, reader);
    order.verify(identity).requirePlatformAdmin(requester);
    order.verify(store).find(filter.capture(), eq(cursor), eq(limit + 1));
    assertThat(filter.getValue())
        .isEqualTo(new AuditTrailFilter(CORRELATION, target.toString(), tenant, null, FROM, NOW));
    order
        .verify(reader)
        .find(
            new DomainEventTraceQuery(
                CORRELATION,
                target,
                tenant,
                FROM,
                NOW,
                cursor.occurredAt(),
                cursor.id(),
                limit + 1));
    verifyNoMoreInteractions(identity);
  }

  @Test
  void mergesAndEnrichesOnlyThePageWithUnsignedHighBits() {
    UUID missing = UUID.randomUUID();
    UUID excluded = UUID.randomUUID();
    AuditTrailRecord a = change(8, new UUID(-1, 0), actor);
    AuditTrailRecord b = change(6, UUID.randomUUID(), missing);
    AuditTrailRecord c = change(4, UUID.randomUUID(), actor);
    AuditTrailRecord d = change(3, UUID.randomUUID(), excluded);
    DomainEventTrace e = event(9, UUID.randomUUID());
    DomainEventTrace f = event(8, new UUID(0, 0));
    DomainEventTrace g = event(5, UUID.randomUUID());
    when(store.find(any(), eq(null), eq(7))).thenReturn(List.of(a, b, c, d));
    when(reader.find(any())).thenReturn(List.of(e, f, g));
    when(identity.accountEmails(requester, Set.of(actor, missing)))
        .thenReturn(Map.of(actor, "actor@example.test"));

    AuditTimelinePage result = service.timeline(query(null, null, null, 6));

    assertThat(result.items())
        .containsExactly(
            new AuditTimelineItem.Event(e), new AuditTimelineItem.Change(a, "actor@example.test"),
            new AuditTimelineItem.Event(f), new AuditTimelineItem.Change(b, null),
            new AuditTimelineItem.Event(g), new AuditTimelineItem.Change(c, "actor@example.test"));
    assertThat(result.next()).isEqualTo(new AuditTimelineCursor(c.occurredAt(), c.id()));
    verify(identity).requirePlatformAdmin(requester);
    verify(identity).accountEmails(requester, Set.of(actor, missing));
    verifyNoMoreInteractions(identity);
    assertThatThrownBy(() -> result.items().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void usesUnsignedLowBitsWhenHighBitsTieAndReturnsNoCursorAtExactLimit() {
    AuditTrailRecord change = change(8, new UUID(0, 0), actor);
    DomainEventTrace event = event(8, new UUID(0, -1));
    when(store.find(any(), eq(null), eq(3))).thenReturn(List.of(change));
    when(reader.find(any())).thenReturn(List.of(event));
    AuditTimelinePage page = service.timeline(query(null, null, null, 2));
    assertThat(page.items())
        .extracting(AuditTimelineItem::id)
        .containsExactly(event.eventId(), change.id());
    assertThat(page.next()).isNull();
  }

  @Test
  void eventOnlyPageNeverLooksUpEmails() {
    DomainEventTrace event = event(5, UUID.randomUUID());
    when(reader.find(any())).thenReturn(List.of(event));
    assertThat(service.timeline(query(null, null, null, 2)))
        .isEqualTo(new AuditTimelinePage(List.of(new AuditTimelineItem.Event(event)), null));
    verify(identity).requirePlatformAdmin(requester);
    verifyNoMoreInteractions(identity);
  }

  @Test
  void skipsOutboxForActorFilterOrNonUuidTarget() {
    service.timeline(query(null, actor, null, 2));
    service.timeline(query("ws:2026-10", null, null, 2));
    verifyNoInteractions(reader);
    verify(store).find(new AuditTrailFilter(CORRELATION, null, tenant, actor, FROM, NOW), null, 3);
    verify(store)
        .find(new AuditTrailFilter(CORRELATION, "ws:2026-10", tenant, null, FROM, NOW), null, 3);
  }

  @Test
  void exportChecksPermissionBeforeValidationAndReads() {
    doThrow(new PlatformAdminAccessDeniedException())
        .when(identity)
        .requirePlatformAdmin(requester);
    AuditTimelineQuery invalid =
        new AuditTimelineQuery(requester, null, null, null, null, null, null, null, 0);
    assertThatThrownBy(() -> service.export(invalid))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    verify(identity).requirePlatformAdmin(requester);
    verifyNoMoreInteractions(identity);
    verifyNoInteractions(store, reader);
  }

  @ParameterizedTest
  @ValueSource(ints = {5000, 5001})
  void exportEnforcesTotalCapAndIgnoresPaging(int events) {
    AuditTrailFilter filter = new AuditTrailFilter(CORRELATION, null, tenant, null, FROM, NOW);
    DomainEventTraceQuery eventQuery =
        new DomainEventTraceQuery(CORRELATION, null, tenant, FROM, NOW, null, null, 10_001);
    when(store.find(filter, null, 10_001))
        .thenReturn(Collections.nCopies(5000, change(6, UUID.randomUUID(), actor)));
    when(reader.find(eventQuery))
        .thenReturn(Collections.nCopies(events, event(5, UUID.randomUUID())));
    AuditTimelineQuery query =
        query(null, null, new AuditTimelineCursor(NOW, UUID.randomUUID()), 0);
    if (events == 5000) assertThat(service.export(query)).hasSize(10_000);
    else
      assertThatThrownBy(() -> service.export(query))
          .isInstanceOf(AuditExportTooLargeException.class);
    InOrder order = inOrder(identity, store, reader);
    order.verify(identity).requirePlatformAdmin(requester);
    order.verify(store).find(filter, null, 10_001);
    order.verify(reader).find(eventQuery);
    verifyNoMoreInteractions(identity, store, reader);
  }

  @Test
  void exportUsesTimelineOrderIncludingUnsignedUuidTies() {
    AuditTrailRecord change = change(8, new UUID(-1, 0), actor);
    DomainEventTrace newer = event(9, UUID.randomUUID());
    DomainEventTrace tied = event(8, new UUID(0, 0));
    when(store.find(any(), eq(null), eq(10_001))).thenReturn(List.of(change));
    when(store.find(any(), eq(null), eq(4))).thenReturn(List.of(change));
    when(reader.find(any())).thenReturn(List.of(newer, tied));
    AuditTimelineQuery query = query(null, null, null, 3);

    List<AuditTimelineItem> exported = service.export(query);
    verify(identity).requirePlatformAdmin(requester);
    verifyNoMoreInteractions(identity);
    assertThat(exported)
        .containsExactly(
            new AuditTimelineItem.Event(newer),
            new AuditTimelineItem.Change(change, null),
            new AuditTimelineItem.Event(tied));
    assertThat(exported).isEqualTo(service.timeline(query).items());
  }

  private AuditTimelineQuery query(
      String target, UUID actorId, AuditTimelineCursor cursor, int limit) {
    return new AuditTimelineQuery(
        requester, CORRELATION, target, tenant, actorId, null, null, cursor, limit);
  }

  private AuditTrailRecord change(int seconds, UUID id, UUID actorId) {
    return new AuditTrailRecord(
        id,
        FROM.plusSeconds(seconds),
        AuditSource.PLATFORM_ADMIN,
        "TENANT_LOCKED",
        actorId,
        tenant,
        "WORKSPACE",
        tenant.toString(),
        CORRELATION,
        null,
        null,
        Map.of("status", "SUSPENDED"));
  }

  private DomainEventTrace event(int seconds, UUID id) {
    return new DomainEventTrace(
        id,
        "test.event",
        tenant,
        tenant,
        CORRELATION,
        "PENDING",
        0,
        FROM.plusSeconds(seconds),
        null);
  }
}
