package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(
    properties = {
      "teachmate.events.kafka.enabled=true",
      "spring.kafka.producer.properties.max.block.ms=500",
      "spring.kafka.producer.properties.request.timeout.ms=500",
      "spring.kafka.producer.properties.delivery.timeout.ms=1000",
      "teachmate.events.kafka.send-timeout=PT2S",
      "teachmate.events.kafka.max-attempts=1",
      "teachmate.events.kafka.fixed-delay=PT0.1S",
      "teachmate.events.outbox.metrics-delay=PT0.2S",
      "management.otlp.metrics.export.enabled=false"
    })
abstract class AttemptOutageFixture extends AttemptApiFixture {
  static final String DEGRADED = "teachmate.events.publisher.degraded";
  static final String PENDING = "teachmate.events.outbox.pending";
  static final String AGE = "teachmate.events.outbox.oldest.pending.age";

  private final MeterRegistry meters;

  AttemptOutageFixture(MeterRegistry meters) {
    this.meters = meters;
  }

  <T> T prompt(String request, Request<T> action) throws Exception {
    long start = System.nanoTime();
    T result = action.run();
    assertThat(Duration.ofNanos(System.nanoTime() - start))
        .as("%s duration", request)
        .isLessThan(Duration.ofSeconds(3));
    return result;
  }

  JsonNode save(Scenario scenario, String id, String selectedKey, int version) throws Exception {
    return save(scenario.student(), id, scenario.question(), selectedKey, version);
  }

  JsonNode save(Actor student, String id, String question, String selectedKey, int version)
      throws Exception {
    String path = answerPath(id, question);
    JsonNode answer =
        prompt(
            "PUT " + path,
            () ->
                data(
                    call(
                        student,
                        put(path),
                        Map.of("selectedKey", selectedKey, "expectedVersion", version - 1)),
                    200));
    assertThat(answer.path("version").asInt()).isEqualTo(version);
    assertThat(answer.path("selectedKey").asString()).isEqualTo(selectedKey);
    return answer;
  }

  void assertSubmitted(Scenario scenario, String id, JsonNode receipt, JsonNode... answers)
      throws Exception {
    JsonNode read =
        prompt("GET attempt", () -> data(read(scenario.student(), PATH + "/" + id), 200));
    assertThat(read.path("status").asString()).isEqualTo("SUBMITTED");
    assertThat(read.path("submittedAt")).isEqualTo(receipt.path("submittedAt"));
    for (JsonNode answer : answers) {
      assertAnswer(read, answer);
    }
  }

  void assertAnswer(JsonNode attempt, JsonNode answer) {
    JsonNode item =
        attempt
            .path("items")
            .valueStream()
            .filter(node -> node.path("questionId").equals(answer.path("questionId")))
            .findFirst()
            .orElseThrow();
    assertThat(item.path("answer")).isEqualTo(answer);
    assertThat(item.path("answerVersion")).isEqualTo(answer.path("version"));
  }

  void assertAnswerLocked(Scenario scenario, String id, int version) throws Exception {
    String path = answerPath(id, scenario.question());
    problem(
        call(scenario.student(), put(path), Map.of("selectedKey", "A", "expectedVersion", version)),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
    problem(
        call(
            scenario.student(),
            delete(path).param("expectedVersion", Integer.toString(version)),
            Map.of()),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
  }

  void assertStoredReceiptKey(Scenario scenario, String id, UUID key) {
    assertThat(
            jdbc.queryForObject(
                """
                SELECT idempotency_key FROM attempt.submission_receipts
                WHERE workspace_id=? AND attempt_id=?
                """,
                UUID.class,
                scenario.teacher().workspaceId(),
                UUID.fromString(id)))
        .isEqualTo(key);
  }

  List<OutboxRow> events(Scenario scenario, String attempt) {
    return jdbc.query(
        """
        SELECT event_id, event_type, status, attempts, last_error
        FROM platform.domain_event_outbox
        WHERE tenant_id=? AND aggregate_id=?
        """,
        (row, index) ->
            new OutboxRow(
                row.getObject("event_id", UUID.class),
                row.getString("event_type"),
                row.getString("status"),
                row.getInt("attempts"),
                row.getString("last_error")),
        scenario.teacher().workspaceId(),
        UUID.fromString(attempt));
  }

  void assertAttemptEvents(List<OutboxRow> events, String status) {
    assertThat(events)
        .extracting(OutboxRow::type)
        .containsExactlyInAnyOrder("attempt.started", "attempt.submitted", "attempt.scored");
    assertThat(events).allSatisfy(event -> assertThat(event.status()).isEqualTo(status));
  }

  double gauge(String name) {
    return meters.get(name).gauge().value();
  }

  private static String answerPath(String id, String question) {
    return PATH + "/" + id + "/answers/" + question;
  }

  @FunctionalInterface
  interface Request<T> {
    T run() throws Exception;
  }

  record OutboxRow(UUID id, String type, String status, int attempts, String lastError) {}
}
