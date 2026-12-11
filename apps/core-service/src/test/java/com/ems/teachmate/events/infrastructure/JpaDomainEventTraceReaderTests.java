package com.ems.teachmate.events.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.events.application.port.out.DomainEventTrace;
import com.ems.teachmate.events.application.port.out.DomainEventTraceQuery;
import com.ems.teachmate.events.application.port.out.DomainEventTraceReader;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class JpaDomainEventTraceReaderTests {
  private static final Instant FROM = Instant.parse("2026-11-25T01:02:03.123456Z");
  private static final Instant TIE = FROM.plusSeconds(1);
  private static final Instant TO = TIE.plusSeconds(1);
  @Autowired DomainEventTraceReader reader;
  @Autowired JdbcTemplate jdbc;

  @Test
  void filtersExactKeysAndPaginatesWithTimestampTies() {
    UUID tenant = UUID.randomUUID(), aggregate = UUID.randomUUID();
    String prefix = "test-" + UUID.randomUUID();
    String correlation = prefix + "." + UUID.randomUUID();
    long group = UUID.randomUUID().getMostSignificantBits();
    DomainEventTrace oldest =
        insert(new UUID(group, 0), tenant, aggregate, correlation, FROM, null);
    DomainEventTrace low = insert(new UUID(group, 1), tenant, aggregate, correlation, TIE, null);
    DomainEventTrace high = insert(new UUID(group, 2), tenant, aggregate, correlation, TIE, TO);
    insert(
        new UUID(group, 3),
        UUID.randomUUID(),
        UUID.randomUUID(),
        "other-" + UUID.randomUUID(),
        TIE,
        null);
    insert(UUID.randomUUID(), tenant, aggregate, correlation, TO, null);
    insert(UUID.randomUUID(), tenant, aggregate, correlation, FROM.minusNanos(1000), null);

    for (DomainEventTraceQuery query :
        List.of(
            page(correlation, null, null, null, 2),
            page(null, aggregate, null, null, 2),
            page(null, null, tenant, null, 2))) {
      assertThat(reader.find(query)).containsExactly(high, low);
      assertThat(
              reader.find(
                  page(query.correlationId(), query.aggregateId(), query.tenantId(), high, 1)))
          .containsExactly(low);
      assertThat(
              reader.find(
                  page(query.correlationId(), query.aggregateId(), query.tenantId(), low, 2)))
          .containsExactly(oldest);
    }
    assertThat(reader.find(page(prefix, null, null, null, 10))).isEmpty();
    assertThat(reader.find(page(correlation, aggregate, UUID.randomUUID(), null, 10))).isEmpty();
  }

  @Test
  void readsLegacyEventsWithoutCorrelationByAggregateAndTenant() {
    UUID tenant = UUID.randomUUID(), aggregate = UUID.randomUUID();
    DomainEventTrace legacy = insert(UUID.randomUUID(), tenant, aggregate, null, FROM, null);
    assertThat(reader.find(page(null, aggregate, null, null, 10))).containsExactly(legacy);
    assertThat(reader.find(page(null, null, tenant, null, 10))).containsExactly(legacy);
  }

  @Test
  void rejectsInvalidQueries() {
    UUID id = UUID.randomUUID();
    assertThatThrownBy(() -> page(" ", null, null, null, 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new DomainEventTraceQuery(null, id, null, TO, FROM, null, null, 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new DomainEventTraceQuery(null, id, null, FROM, TO, TIE, null, 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new DomainEventTraceQuery(null, id, null, FROM, TO, null, id, 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> page(null, id, null, null, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private DomainEventTraceQuery page(
      String correlation, UUID aggregate, UUID tenant, DomainEventTrace cursor, int limit) {
    return new DomainEventTraceQuery(
        correlation,
        aggregate,
        tenant,
        FROM,
        TO,
        cursor == null ? null : cursor.createdAt(),
        cursor == null ? null : cursor.eventId(),
        limit);
  }

  private DomainEventTrace insert(
      UUID id, UUID tenant, UUID aggregate, String correlation, Instant at, Instant published) {
    String status = published == null ? "FAILED" : "PUBLISHED";
    jdbc.update(
        """
        INSERT INTO platform.domain_event_outbox
          (event_id, topic, partition_key, event_type, tenant_id, aggregate_id, correlation_id,
           status, attempts, next_attempt_at, created_at, published_at, payload, last_error)
        VALUES (?, 'fixture-topic', 'fixture-partition', 'test.event', ?, ?, ?, ?, 2, ?, ?, ?, '{}',
                'fixture error')
        """,
        id,
        tenant,
        aggregate,
        correlation,
        status,
        Timestamp.from(at),
        Timestamp.from(at),
        published == null ? null : Timestamp.from(published));
    return new DomainEventTrace(
        id, "test.event", tenant, aggregate, correlation, status, 2, at, published);
  }
}
