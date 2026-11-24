package com.ems.teachmate.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.BatchOutcome;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.EventDeliveryException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(properties = "teachmate.events.kafka.enabled=false")
class DomainEventOutboxRelayTests {
  private static final Instant NOW = Instant.parse("2000-01-01T00:00:00Z");
  private final UUID tenantId = UUID.randomUUID();
  @Autowired DomainEventOutboxRelay relay;
  @Autowired JdbcTemplate jdbc;

  @AfterEach
  void cleanup() {
    jdbc.update("DELETE FROM platform.domain_event_outbox WHERE tenant_id = ?", tenantId);
  }

  @Test
  void brokerOutageNeverExhaustsEventAndRecoveryPublishesOnce() {
    UUID id = insert(0);
    for (int attempt = 1; attempt <= 15; attempt++) {
      BatchOutcome result =
          relay.publishBatch(
              50,
              3,
              (event, deadLetter) -> {
                assertThat(event.eventId()).isEqualTo(id);
                assertThat(deadLetter).isFalse();
                throw new EventDeliveryException(new Exception("offline"), true);
              },
              NOW);
      assertThat(result.brokerUnavailable()).isTrue();
      assertThat(result.failed()).isEqualTo(1);
      assertThat(row(id)).containsEntry("status", "PENDING").containsEntry("attempts", attempt);
      assertThat(nextAttempt(id)).isEqualTo(NOW);
    }
    List<UUID> sent = new ArrayList<>();
    BatchOutcome recovered =
        relay.publishBatch(
            50,
            3,
            (event, deadLetter) -> {
              assertThat(deadLetter).isFalse();
              assertThat(event.attempts()).isEqualTo(15);
              assertThat(event.correlationId()).isEqualTo("relay-correlation");
              assertThat(event.lastError()).contains("offline");
              sent.add(event.eventId());
            },
            NOW);
    assertThat(recovered.published()).isEqualTo(1);
    assertThat(row(id)).containsEntry("status", "PUBLISHED");
    relay.publishBatch(50, 3, (event, deadLetter) -> sent.add(event.eventId()), NOW);
    assertThat(sent).containsExactly(id);
  }

  @Test
  void outageStopsBatchWithoutReschedulingSameTenantEvents() {
    UUID first = insert(0);
    UUID second = insert(1);
    UUID third = insert(2);
    List<UUID> sent = new ArrayList<>();
    relay.publishBatch(
        3,
        3,
        (event, deadLetter) -> {
          sent.add(event.eventId());
          throw new EventDeliveryException(new Exception("offline"), true);
        },
        NOW.plusSeconds(2));
    assertThat(sent).containsExactly(first);
    assertThat(nextAttempt(first)).isEqualTo(NOW);
    assertThat(row(second)).containsEntry("attempts", 0);
    assertThat(row(third)).containsEntry("attempts", 0);
    assertThat(nextAttempt(second)).isEqualTo(NOW.plusSeconds(1));
    assertThat(nextAttempt(third)).isEqualTo(NOW.plusSeconds(2));
  }

  @Test
  void rejectionBackoffLeadsToFailedAndDltRetriesUntilSuccess() {
    UUID id = insert(0);
    Instant now = NOW;
    for (int attempt = 1; attempt <= 10; attempt++) {
      Instant attemptedAt = now;
      relay.publishBatch(
          50,
          10,
          (event, deadLetter) -> {
            assertThat(deadLetter).isFalse();
            throw new IllegalArgumentException("x".repeat(600));
          },
          now);
      assertThat(row(id))
          .containsEntry("attempts", attempt)
          .containsEntry("status", attempt == 10 ? "FAILED" : "PENDING");
      assertThat((String) row(id).get("last_error"))
          .hasSize(500)
          .startsWith("IllegalArgumentException: ");
      now = nextAttempt(id);
      assertThat(now).isEqualTo(attemptedAt.plusSeconds(Math.min(300, 1L << (attempt - 1))));
      assertThat(
              relay
                  .publishBatch(
                      50,
                      10,
                      (event, deadLetter) -> {
                        throw new AssertionError("Not due yet");
                      },
                      now.minusMillis(1))
                  .failed())
          .isZero();
    }
    relay.publishBatch(
        50,
        10,
        (event, deadLetter) -> {
          assertThat(deadLetter).isTrue();
          throw new EventDeliveryException(new Exception("DLT offline"), true);
        },
        now);
    assertThat(row(id)).containsEntry("status", "FAILED").containsEntry("attempts", 11);
    assertThat(nextAttempt(id)).isEqualTo(now.plusSeconds(300));
    BatchOutcome result =
        relay.publishBatch(
            50,
            10,
            (event, deadLetter) -> {
              assertThat(deadLetter).isTrue();
              assertThat(event.lastError()).contains("DLT offline");
            },
            nextAttempt(id));
    assertThat(result.deadLettered()).isEqualTo(1);
    assertThat(row(id)).containsEntry("status", "DEAD_LETTERED");
    relay.publishBatch(
        50,
        10,
        (event, deadLetter) -> {
          throw new AssertionError("Terminal event selected");
        },
        nextAttempt(id));
  }

  @Test
  void rejectedEventDoesNotStopRemainingBatch() {
    UUID first = insert(0);
    UUID second = insert(1);
    List<UUID> sent = new ArrayList<>();
    BatchOutcome result =
        relay.publishBatch(
            2,
            3,
            (event, deadLetter) -> {
              assertThat(deadLetter).isFalse();
              sent.add(event.eventId());
              if (event.eventId().equals(first))
                throw new IllegalArgumentException("Invalid event");
            },
            NOW.plusSeconds(1));
    assertThat(sent).containsExactly(first, second);
    assertThat(result.brokerUnavailable()).isFalse();
    assertThat(result.failed()).isEqualTo(1);
    assertThat(result.published()).isEqualTo(1);
    assertThat(row(first)).containsEntry("status", "PENDING").containsEntry("attempts", 1);
    assertThat(row(second)).containsEntry("status", "PUBLISHED").containsEntry("attempts", 0);
  }

  private UUID insert(int offset) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO platform.domain_event_outbox
        (event_id, topic, partition_key, event_type, tenant_id, aggregate_id, payload,
         status, attempts, next_attempt_at, created_at, correlation_id)
        VALUES (?, 'test', ?, 'test.event', ?, ?, '{}', 'PENDING', 0, ?, ?, 'relay-correlation')
        """,
        id,
        tenantId.toString(),
        tenantId,
        UUID.randomUUID(),
        Timestamp.from(NOW.plusSeconds(offset)),
        Timestamp.from(NOW.plusSeconds(offset)));
    return id;
  }

  private Map<String, Object> row(UUID id) {
    return jdbc.queryForMap(
        "SELECT status, attempts, last_error FROM platform.domain_event_outbox WHERE event_id = ?",
        id);
  }

  private Instant nextAttempt(UUID id) {
    return jdbc.queryForObject(
            "SELECT next_attempt_at FROM platform.domain_event_outbox WHERE event_id = ?",
            Timestamp.class,
            id)
        .toInstant();
  }
}
