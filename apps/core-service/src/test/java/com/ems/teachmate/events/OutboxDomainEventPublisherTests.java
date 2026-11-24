package com.ems.teachmate.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(properties = "teachmate.events.kafka.enabled=false")
class OutboxDomainEventPublisherTests {
  private final UUID tenantId = UUID.randomUUID();
  @Autowired DomainEventPublisher events;
  @Autowired TransactionTemplate transactions;
  @Autowired JdbcTemplate jdbc;
  @Autowired EntityManager entityManager;

  @AfterEach
  void cleanup() {
    jdbc.update("DELETE FROM platform.domain_event_outbox WHERE tenant_id = ?", tenantId);
  }

  @Test
  void requiresExistingTransaction() {
    assertThatThrownBy(() -> events.publish(event()))
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThat(count()).isZero();
  }

  @Test
  void rollsBackOutboxWithCallerTransaction() {
    transactions.executeWithoutResult(
        status -> {
          events.publish(event());
          entityManager.flush();
          assertThat(count()).isEqualTo(1);
          status.setRollbackOnly();
        });
    assertThat(count()).isZero();
  }

  @Test
  void commitsPendingEventWithCorrelationId() {
    DomainEventEnvelope event = event();
    transactions.executeWithoutResult(status -> events.publish(event));
    assertThat(count()).isEqualTo(1);
    assertThat(
            jdbc.queryForMap(
                "SELECT status, correlation_id FROM platform.domain_event_outbox WHERE event_id = ?",
                event.eventId()))
        .containsEntry("status", "PENDING")
        .containsEntry("correlation_id", "publisher-correlation");
  }

  private int count() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM platform.domain_event_outbox WHERE tenant_id = ?",
        Integer.class,
        tenantId);
  }

  private DomainEventEnvelope event() {
    Instant now = Instant.now();
    return new DomainEventEnvelope(
        UUID.randomUUID(),
        "classroom.created",
        1,
        tenantId,
        UUID.randomUUID(),
        now,
        now,
        "publisher-correlation",
        null,
        "core-service",
        Map.of());
  }
}
