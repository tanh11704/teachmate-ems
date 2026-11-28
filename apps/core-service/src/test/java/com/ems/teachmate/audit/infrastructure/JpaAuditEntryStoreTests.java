package com.ems.teachmate.audit.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.port.out.CurrentCorrelation;
import com.ems.teachmate.audit.application.query.AuditTimelineCursor;
import com.ems.teachmate.audit.application.query.AuditTrailFilter;
import com.ems.teachmate.audit.application.query.AuditTrailRecord;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.mapper.AuditEntryPersistenceMapper;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.repository.JpaAuditEntryRepository;
import com.ems.teachmate.observability.CorrelationIdFilter;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class JpaAuditEntryStoreTests {
  @Autowired AuditEntryStore store;
  @Autowired AuditTrailRecorder recorder;
  @Autowired CurrentCorrelation correlation;
  @Autowired JpaAuditEntryRepository repository;
  @Autowired AuditEntryPersistenceMapper mapper;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager transactions;
  @Autowired Flyway flyway;

  private AuditEntry entry(Map<String, Object> previous, Map<String, Object> next) {
    return new AuditEntry(
        UUID.randomUUID(),
        Instant.parse("2026-11-25T01:02:03.123456789Z"),
        AuditSource.PLATFORM_ADMIN,
        new AuditAction("TENANT_LOCKED"),
        UUID.randomUUID(),
        previous == null ? null : UUID.randomUUID(),
        AuditTarget.of("WORKSPACE", UUID.randomUUID()),
        "test-" + UUID.randomUUID(),
        previous == null ? null : "Kiểm thử",
        previous,
        next);
  }

  private RecordAuditCommand command(AuditEntry entry) {
    return new RecordAuditCommand(
        entry.source(),
        entry.action().value(),
        entry.actorId(),
        entry.tenantId(),
        entry.target().type(),
        entry.target().id(),
        entry.reason(),
        entry.previous(),
        entry.next(),
        entry.occurredAt());
  }

  private int count(UUID id) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM platform.audit_trail WHERE id = ?", Integer.class, id);
  }

  @Test
  void roundTripsAllFieldsAndNullableSnapshotsAtMicrosecondPrecision() {
    Map<String, Object> snapshot = new LinkedHashMap<>();
    snapshot.put("status", null);
    snapshot.put("permissions", List.of("READ"));
    for (AuditEntry entry :
        List.of(entry(snapshot, Map.of("status", "LOCKED")), entry(null, snapshot))) {
      store.append(entry);
      assertThat(mapper.toDomain(repository.findById(entry.id()).orElseThrow(), json))
          .isEqualTo(entry);
      assertThat(
              jdbc.queryForObject(
                  "SELECT jsonb_typeof(changes) FROM platform.audit_trail WHERE id = ?",
                  String.class,
                  entry.id()))
          .isEqualTo("object");
    }
  }

  @Test
  void rejectsDuplicateIdsInsteadOfMergingExistingAudit() {
    AuditEntry entry = entry(null, Map.of());
    store.append(entry);
    assertThatThrownBy(() -> store.append(entry)).isInstanceOf(DataAccessException.class);
    assertThat(count(entry.id())).isEqualTo(1);
  }

  @Test
  void databaseRejectsUpdatesAndDeletes() {
    AuditEntry entry = entry(null, Map.of());
    store.append(entry);
    for (String sql :
        List.of(
            "UPDATE platform.audit_trail SET reason = 'changed' WHERE id = ?",
            "DELETE FROM platform.audit_trail WHERE id = ?")) {
      assertThatThrownBy(() -> jdbc.update(sql, entry.id()))
          .isInstanceOf(DataAccessException.class);
    }
    assertThat(count(entry.id())).isEqualTo(1);
  }

  @Test
  void databaseEnforcesSixteenKilobyteJsonLimit() {
    AuditEntry oversized = entry(null, Map.of("description", "x".repeat(16384)));
    assertThatThrownBy(() -> store.append(oversized))
        .isInstanceOf(DataAccessException.class)
        .hasStackTraceContaining("audit_trail_changes_size");
    assertThat(count(oversized.id())).isZero();
  }

  @Test
  void recorderJoinsTransactionAndRollsBackWithCaller() {
    AuditEntry entry = entry(null, Map.of());
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              recorder.record(command(entry));
              assertThat(
                      jdbc.queryForObject(
                          "SELECT count(*) FROM platform.audit_trail WHERE target_id = ?",
                          Integer.class,
                          entry.target().id()))
                  .isEqualTo(1);
              status.setRollbackOnly();
            });
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.audit_trail WHERE target_id = ?",
                Integer.class,
                entry.target().id()))
        .isZero();
  }

  @Test
  void recorderRejectsCallsWithoutTransaction() {
    assertThatThrownBy(() -> recorder.record(command(entry(null, Map.of()))))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  void readsMdcAndGeneratesSafeFallbackWithoutChangingMdc() {
    String original = MDC.get(CorrelationIdFilter.ATTRIBUTE);
    try {
      MDC.put(CorrelationIdFilter.ATTRIBUTE, "request-audit-1");
      assertThat(correlation.correlationId()).isEqualTo("request-audit-1");
      AuditEntry entry = entry(null, Map.of());
      new TransactionTemplate(transactions)
          .executeWithoutResult(status -> recorder.record(command(entry)));
      assertThat(
              jdbc.queryForObject(
                  "SELECT correlation_id FROM platform.audit_trail WHERE target_id = ?",
                  String.class,
                  entry.target().id()))
          .isEqualTo("request-audit-1");
      for (String invalid : List.of("", "bad value", "x".repeat(129))) {
        MDC.put(CorrelationIdFilter.ATTRIBUTE, invalid);
        assertThat(correlation.correlationId()).matches("sys-[0-9a-f-]{36}");
        assertThat(MDC.get(CorrelationIdFilter.ATTRIBUTE)).isEqualTo(invalid);
      }
      MDC.remove(CorrelationIdFilter.ATTRIBUTE);
      String first = correlation.correlationId();
      assertThat(UUID.fromString(first.substring(4))).isNotNull();
      assertThat(correlation.correlationId()).startsWith("sys-").isNotEqualTo(first);
      assertThat(MDC.get(CorrelationIdFilter.ATTRIBUTE)).isNull();
    } finally {
      if (original == null) MDC.remove(CorrelationIdFilter.ATTRIBUTE);
      else MDC.put(CorrelationIdFilter.ATTRIBUTE, original);
    }
  }

  @Test
  void validatesFreshDatabaseMigrationAndAllIndexes() {
    flyway.validate();
    assertThat(
            jdbc.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'platform'", String.class))
        .contains(
            "audit_trail_pkey",
            "audit_trail_correlation_idx",
            "audit_trail_target_idx",
            "audit_trail_tenant_idx",
            "domain_event_outbox_correlation_idx",
            "domain_event_outbox_aggregate_idx",
            "domain_event_outbox_tenant_time_idx");
  }

  @Test
  void findsExactKeysWithinWindowAndPaginatesTimestampTies() {
    Instant from = Instant.parse("2026-11-24T01:02:03.123456Z");
    Instant tie = from.plusSeconds(1);
    Instant to = tie.plusSeconds(1);
    UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID(), target = UUID.randomUUID();
    String prefix = "ref-" + UUID.randomUUID();
    String correlationId = prefix + "." + UUID.randomUUID();
    UUID base = UUID.randomUUID();
    AuditEntry first = insertEntry(base, from, tenant, actor, target, correlationId);
    AuditEntry low =
        insertEntry(
            new UUID(base.getMostSignificantBits(), 1), tie, tenant, actor, target, correlationId);
    AuditEntry high =
        insertEntry(
            new UUID(base.getMostSignificantBits(), 2),
            tie,
            tenant,
            UUID.randomUUID(),
            target,
            correlationId);
    insertEntry(UUID.randomUUID(), to, tenant, actor, target, correlationId);
    insertEntry(UUID.randomUUID(), from.minusNanos(1000), tenant, actor, target, correlationId);

    insertEntry(
        new UUID(base.getMostSignificantBits(), 3),
        tie,
        UUID.randomUUID(),
        actor,
        UUID.randomUUID(),
        "other-" + UUID.randomUUID());

    AuditTrailFilter byCorrelation =
        AuditTrailFilter.of(correlationId, null, null, null, from, to, to);
    AuditTrailFilter byTarget =
        AuditTrailFilter.of(null, target.toString(), null, null, from, to, to);
    AuditTrailFilter byTenant = AuditTrailFilter.of(null, null, tenant, null, from, to, to);
    for (AuditTrailFilter filter : List.of(byCorrelation, byTarget, byTenant)) {
      List<AuditTrailRecord> page = store.find(filter, null, 2);
      assertThat(page).extracting(AuditTrailRecord::id).containsExactly(high.id(), low.id());
      assertThat(store.find(filter, new AuditTimelineCursor(tie, low.id()), 2))
          .extracting(AuditTrailRecord::id)
          .containsExactly(first.id());
      assertThat(store.find(filter, new AuditTimelineCursor(tie, high.id()), 1))
          .extracting(AuditTrailRecord::id)
          .containsExactly(low.id());
    }
    assertThat(store.find(AuditTrailFilter.of(prefix, null, null, null, from, to, to), null, 10))
        .isEmpty();
    AuditTrailFilter byActor =
        AuditTrailFilter.of(correlationId, target.toString(), tenant, actor, from, to, to);
    assertThat(store.find(byActor, null, 10))
        .extracting(AuditTrailRecord::id)
        .containsExactly(low.id(), first.id());
  }

  @Test
  void readsHistoricalSnapshotWithoutRunningWriteValidation() {
    AuditEntry row = entry(null, Map.of());
    jdbc.update(
        """
        INSERT INTO platform.audit_trail
          (id, occurred_at, source, action, actor_account_id, target_type, target_id, correlation_id, changes)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
        """,
        row.id(),
        java.sql.Timestamp.from(row.occurredAt()),
        row.source().name(),
        row.action().value(),
        row.actorId(),
        row.target().type(),
        row.target().id(),
        row.correlationId(),
        "{\"previous\":null,\"next\":{\"nested\":{\"apiToken\":\"fixture\"}}}");
    AuditTrailFilter filter =
        AuditTrailFilter.of(
            row.correlationId(),
            null,
            null,
            null,
            row.occurredAt(),
            row.occurredAt().plusSeconds(1),
            row.occurredAt());
    assertThat(store.find(filter, null, 1))
        .containsExactly(
            new AuditTrailRecord(
                row.id(),
                row.occurredAt(),
                row.source(),
                row.action().value(),
                row.actorId(),
                null,
                row.target().type(),
                row.target().id(),
                row.correlationId(),
                null,
                null,
                Map.of("nested", Map.of("apiToken", "fixture"))));
  }

  private AuditEntry insertEntry(
      UUID id, Instant at, UUID tenant, UUID actor, UUID target, String correlationId) {
    AuditEntry entry =
        new AuditEntry(
            id,
            at,
            AuditSource.PLATFORM_ADMIN,
            new AuditAction("TENANT_LOCKED"),
            actor,
            tenant,
            AuditTarget.of("WORKSPACE", target),
            correlationId,
            null,
            null,
            Map.of());
    store.append(entry);
    return entry;
  }
}
