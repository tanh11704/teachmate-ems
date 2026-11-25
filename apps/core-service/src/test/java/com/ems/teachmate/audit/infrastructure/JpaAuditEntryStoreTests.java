package com.ems.teachmate.audit.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.port.out.CurrentCorrelation;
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
            "audit_trail_time_idx",
            "audit_trail_correlation_idx",
            "audit_trail_target_idx",
            "audit_trail_tenant_idx",
            "audit_trail_actor_idx",
            "domain_event_outbox_correlation_idx",
            "domain_event_outbox_aggregate_idx");
  }
}
