package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = "spring.kafka.bootstrap-servers=localhost:1")
class AttemptIntelligenceOutageApiTests extends AttemptOutageFixture {
  private final TransactionTemplate transactions;

  @Autowired
  AttemptIntelligenceOutageApiTests(MeterRegistry meters, TransactionTemplate transactions) {
    super(meters);
    this.transactions = transactions;
  }

  @Test
  void startsSavesSubmitsAndReplaysReceiptWhileIntelligenceIsOffline() throws Exception {
    Scenario scenario = scenario(1, 600, -10, 1200);
    assertThat(countAttempts(scenario.assignmentId())).isZero();

    String id = prompt("POST attempt", () -> started(scenario));
    save(scenario, id, "B", 1);
    at(NOW.plusSeconds(1));
    JsonNode latest = save(scenario, id, "C", 2);

    UUID key = UUID.randomUUID();
    Map<String, Integer> versions = Map.of(scenario.question(), 2);
    JsonNode original =
        prompt("POST submit", () -> envelope(submit(scenario.student(), id, key, versions), 200));
    JsonNode receipt = original.path("data");
    assertThat(receipt.path("attemptId").asString()).isEqualTo(id);
    assertThat(receipt.path("status").asString()).isEqualTo("SUBMITTED");
    assertThat(receipt.path("submittedAt").asString()).isEqualTo(NOW.plusSeconds(1).toString());
    JsonNode retry =
        prompt(
            "POST submit retry",
            () -> envelope(submit(scenario.student(), id, key, versions), 200));
    assertThat(retry).isEqualTo(original);
    assertSubmitted(scenario, id, receipt, latest);
    assertAnswerLocked(scenario, id, 2);

    assertThat(receiptCount(id)).isEqualTo(1);
    assertStoredReceiptKey(scenario, id, key);
    assertThat(outbox(id).path("payload").path("idempotencyKey").asString())
        .isEqualTo(key.toString());
    List<OutboxRow> pending = events(scenario, id);
    assertAttemptEvents(pending, "PENDING");
    for (OutboxRow event : pending) {
      assertRemainsPendingAcrossBrokerFailure(scenario, id, event);
    }
    assertAttemptEvents(events(scenario, id), "PENDING");
    assertSubmitted(scenario, id, receipt, latest);

    // No OTLP registry is enabled in this context.
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(
            () -> {
              assertThat(gauge(DEGRADED)).isEqualTo(1);
              assertThat(gauge(PENDING)).isGreaterThanOrEqualTo(2);
              assertThat(gauge(AGE)).isPositive();
            });
  }

  private void assertRemainsPendingAcrossBrokerFailure(
      Scenario scenario, String id, OutboxRow target) {
    transactions.executeWithoutResult(
        status -> {
          // The relay stops on the first broker error. Hold the other rows so its actual
          // scheduled worker can reach this event via SKIP LOCKED, without changing the queue.
          jdbc.queryForList(
              """
              SELECT event_id FROM platform.domain_event_outbox
              WHERE tenant_id=? AND status IN ('PENDING', 'FAILED') AND event_id<>?
              ORDER BY created_at FOR UPDATE
              """,
              UUID.class,
              scenario.teacher().workspaceId(),
              target.id());
          await()
              .pollInSameThread()
              .atMost(Duration.ofSeconds(20))
              .untilAsserted(
                  () -> {
                    List<OutboxRow> rows = events(scenario, id);
                    assertAttemptEvents(rows, "PENDING");
                    assertThat(rows)
                        .filteredOn(row -> row.id().equals(target.id()))
                        .singleElement()
                        .satisfies(
                            row -> {
                              assertThat(row.attempts()).isGreaterThanOrEqualTo(1);
                              assertThat(row.lastError()).isNotBlank();
                            });
                  });
        });
  }
}
