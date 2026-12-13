package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.BatchOutcome;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;

class AttemptOutboxRecoveryTests extends AttemptOutageFixture {
  private static final String TOPIC = "teachmate.domain-events.v1";
  private static final KafkaContainer KAFKA = kafka();

  private final DomainEventOutboxRelay relay;
  private final KafkaTemplate<String, String> kafka;

  @Autowired
  AttemptOutboxRecoveryTests(
      MeterRegistry meters, DomainEventOutboxRelay relay, KafkaTemplate<String, String> kafka) {
    super(meters);
    this.relay = relay;
    this.kafka = kafka;
  }

  private static KafkaContainer kafka() {
    KafkaContainer container = new KafkaContainer(DockerImageName.parse("apache/kafka:4.1.2"));
    container.start();
    return container;
  }

  @DynamicPropertySource
  static void kafkaProperties(DynamicPropertyRegistry properties) {
    properties.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
  }

  @Test
  void publishesPendingAttemptEventsOnceAfterBrokerRecovers() throws Exception {
    Scenario existing = mixedQuestionScenario();
    Scenario scenario = scenario(1, 600, -10, 1200);
    String existingId = started(existing);
    JsonNode beforeOutage = save(existing, existingId, "A", 1);
    JsonNode existingDraft = data(read(existing.student(), PATH + "/" + existingId), 200);
    String unchangedQuestion =
        existingDraft
            .path("items")
            .valueStream()
            .filter(item -> "MULTIPLE_CHOICE".equals(item.path("type").asString()))
            .map(item -> item.path("questionId").asString())
            .filter(question -> !existing.question().equals(question))
            .findFirst()
            .orElseThrow();
    JsonNode unchanged = save(existing.student(), existingId, unchangedQuestion, "B", 1);
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(
            () -> {
              assertThat(events(existing, existingId))
                  .singleElement()
                  .satisfies(row -> assertThat(row.status()).isEqualTo("PUBLISHED"));
              assertThat(gauge(PENDING)).isZero();
              assertThat(gauge(DEGRADED)).isZero();
            });

    UUID key = UUID.randomUUID();
    String id;
    JsonNode answer;
    JsonNode receipt;
    JsonNode existingAnswer;
    JsonNode existingReceipt;
    List<OutboxRow> pending;
    KAFKA.getDockerClient().pauseContainerCmd(KAFKA.getContainerId()).exec();
    try {
      // Fail before a produce request can be buffered by the paused broker. The next
      // send needs fresh metadata, so this models an unreachable broker, not a lost ack.
      kafka.getProducerFactory().reset();
      id = prompt("POST attempt", () -> started(scenario));
      answer = save(scenario, id, "B", 1);
      at(NOW.plusSeconds(1));
      receipt =
          prompt(
              "POST submit",
              () -> data(submit(scenario.student(), id, key, Map.of(scenario.question(), 1)), 200));
      assertThat(receipt.path("status").asString()).isEqualTo("SUBMITTED");
      assertStoredReceiptKey(scenario, id, key);

      JsonNode draft = data(read(existing.student(), PATH + "/" + existingId), 200);
      assertAnswer(draft, beforeOutage);
      assertAnswer(draft, unchanged);
      existingAnswer = save(existing, existingId, "C", 2);
      existingReceipt =
          data(
              submit(
                  existing.student(),
                  existingId,
                  UUID.randomUUID(),
                  Map.of(existing.question(), 2, unchangedQuestion, 1)),
              200);

      await()
          .atMost(Duration.ofSeconds(20))
          .untilAsserted(
              () -> {
                List<OutboxRow> rows = events(scenario, id);
                assertAttemptEvents(rows, "PENDING");
                assertThat(rows)
                    .anySatisfy(
                        row -> {
                          assertThat(row.attempts()).isPositive();
                          assertThat(row.lastError()).isNotBlank();
                        });
                assertThat(gauge(DEGRADED)).isEqualTo(1);
                assertThat(gauge(PENDING)).isGreaterThanOrEqualTo(2);
              });
      pending = events(scenario, id);
    } finally {
      KAFKA.getDockerClient().unpauseContainerCmd(KAFKA.getContainerId()).exec();
    }

    await()
        .atMost(Duration.ofSeconds(90))
        .untilAsserted(
            () -> {
              assertAttemptEvents(events(scenario, id), "PUBLISHED");
              assertAttemptEvents(events(existing, existingId), "PUBLISHED");
              assertThat(gauge(DEGRADED)).isZero();
              assertThat(gauge(PENDING)).isZero();
              assertThat(gauge(AGE)).isZero();
            });
    assertThat(
            relay.publishBatch(
                50,
                1,
                (event, deadLetter) -> {
                  throw new AssertionError("Drained outbox attempted another delivery");
                },
                Instant.now()))
        .isEqualTo(new BatchOutcome(0, 0, 0, false));

    assertKafkaEvents(scenario, id, key, pending);
    assertThat(receiptCount(id)).isEqualTo(1);
    assertSubmitted(scenario, id, receipt, answer);
    assertSubmitted(existing, existingId, existingReceipt, existingAnswer, unchanged);
    assertAnswerLocked(scenario, id, 1);
    assertAnswerLocked(existing, existingId, 2);
  }

  private void assertKafkaEvents(Scenario scenario, String id, UUID key, List<OutboxRow> pending) {
    Map<String, Object> properties =
        KafkaTestUtils.consumerProps(KAFKA.getBootstrapServers(), "attempt-recovery-" + id, false);
    properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    List<UUID> eventIds = new ArrayList<>();
    try (Consumer<String, String> consumer =
        new DefaultKafkaConsumerFactory<String, String>(
                properties, new StringDeserializer(), new StringDeserializer())
            .createConsumer()) {
      consumer.subscribe(List.of(TOPIC));
      long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
      boolean receivedExpectedEvents = false;
      while (System.nanoTime() < deadline) {
        for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(250))) {
          JsonNode event = json.readTree(record.value());
          if (!id.equals(event.path("aggregateId").asString())) continue;
          UUID eventId = UUID.fromString(event.path("eventId").asString());
          OutboxRow expected =
              pending.stream().filter(row -> row.id().equals(eventId)).findFirst().orElseThrow();
          eventIds.add(eventId);
          assertThat(record.key()).isEqualTo(scenario.teacher().workspaceId().toString());
          assertThat(event.path("eventType").asString()).isEqualTo(expected.type());
          if ("attempt.submitted".equals(expected.type())) {
            assertThat(event.path("payload").path("idempotencyKey").asString())
                .isEqualTo(key.toString());
          }
        }
        if (!receivedExpectedEvents && eventIds.size() >= pending.size()) {
          receivedExpectedEvents = true;
          deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        }
      }
    }
    assertThat(eventIds)
        .containsExactlyInAnyOrderElementsOf(pending.stream().map(OutboxRow::id).toList());
  }
}
