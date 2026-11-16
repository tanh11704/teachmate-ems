package com.ems.teachmate.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(
    properties = {
      "teachmate.events.kafka.enabled=true",
      "teachmate.events.kafka.fixed-delay=PT0.1S"
    })
class KafkaOutboxIntegrationTests {
  private static final String TOPIC = "teachmate.domain-events.v1";
  private static final String DEAD_LETTER_TOPIC = "teachmate.domain-events.dlt.v1";

  static final KafkaContainer KAFKA = kafka();

  private static KafkaContainer kafka() {
    // Match the Compose JVM image; the native 4.1.0 image segfaults on the CI runner.
    KafkaContainer container = new KafkaContainer(DockerImageName.parse("apache/kafka:4.1.2"));
    container.start();
    return container;
  }

  @DynamicPropertySource
  static void kafkaProperties(DynamicPropertyRegistry properties) {
    properties.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
  }

  @Autowired DomainEventPublisher events;

  @Autowired JdbcTemplate jdbc;

  @Autowired ObjectMapper json;

  @Autowired TransactionTemplate transactions;

  @Test
  void publishesCommittedOutboxEventToKafkaWithTenantPartitionKey() throws Exception {
    UUID tenantId = UUID.randomUUID();
    UUID aggregateId = UUID.randomUUID();
    UUID eventId = UUID.randomUUID();
    Instant now = Instant.now();
    transactions.executeWithoutResult(
        status ->
            events.publish(
                new DomainEventEnvelope(
                    eventId,
                    "classroom.created",
                    1,
                    tenantId,
                    aggregateId,
                    now,
                    now,
                    UUID.randomUUID().toString(),
                    null,
                    "core-service",
                    Map.of(
                        "classroomId",
                        aggregateId.toString(),
                        "createdBy",
                        UUID.randomUUID().toString(),
                        "name",
                        "Kafka test"))));

    Map<String, Object> properties =
        KafkaTestUtils.consumerProps(KAFKA.getBootstrapServers(), "outbox-test", true);
    properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    try (Consumer<String, String> consumer =
        new DefaultKafkaConsumerFactory<String, String>(
                properties, new StringDeserializer(), new StringDeserializer())
            .createConsumer()) {
      consumer.subscribe(List.of(TOPIC));
      ConsumerRecord<String, String> record =
          KafkaTestUtils.getSingleRecord(consumer, TOPIC, Duration.ofSeconds(20));
      JsonNode envelope = json.readTree(record.value());
      assertThat(record.key()).isEqualTo(tenantId.toString());
      assertThat(
              new String(
                  record.headers().lastHeader("correlationId").value(), StandardCharsets.UTF_8))
          .isEqualTo(json.readTree(record.value()).path("correlationId").asString());
      assertThat(envelope.path("eventId").asString()).isEqualTo(eventId.toString());
      assertThat(envelope.path("tenantId").asString()).isEqualTo(tenantId.toString());
    }

    awaitPublished(eventId);
  }

  @Test
  void publishesExhaustedEventToDeadLetterTopic() throws Exception {
    UUID eventId = UUID.randomUUID();
    UUID tenantId = UUID.randomUUID();
    UUID aggregateId = UUID.randomUUID();
    Instant now = Instant.now();
    String payload =
        json.writeValueAsString(
            new DomainEventEnvelope(
                eventId,
                "classroom.created",
                1,
                tenantId,
                aggregateId,
                now,
                now,
                UUID.randomUUID().toString(),
                null,
                "core-service",
                Map.of("classroomId", aggregateId.toString())));
    jdbc.update(
        """
        INSERT INTO platform.domain_event_outbox (
          event_id, topic, partition_key, event_type, tenant_id, aggregate_id, payload,
          status, attempts, next_attempt_at, created_at, last_error
        ) VALUES (?, ?, ?, ?, ?, ?, ?, 'FAILED', 10, ?, ?, 'Event rejected')
        """,
        eventId,
        TOPIC,
        tenantId.toString(),
        "classroom.created",
        tenantId,
        aggregateId,
        payload,
        Timestamp.from(now),
        Timestamp.from(now));

    Map<String, Object> properties =
        KafkaTestUtils.consumerProps(KAFKA.getBootstrapServers(), "outbox-dlt-" + eventId, true);
    properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    try (Consumer<String, String> consumer =
        new DefaultKafkaConsumerFactory<String, String>(
                properties, new StringDeserializer(), new StringDeserializer())
            .createConsumer()) {
      consumer.subscribe(List.of(DEAD_LETTER_TOPIC));
      ConsumerRecord<String, String> record =
          KafkaTestUtils.getSingleRecord(consumer, DEAD_LETTER_TOPIC, Duration.ofSeconds(20));
      assertThat(
              new String(record.headers().lastHeader("dltReason").value(), StandardCharsets.UTF_8))
          .isEqualTo("Event rejected");
      assertThat(
              new String(record.headers().lastHeader("attempts").value(), StandardCharsets.UTF_8))
          .isEqualTo("10");
      assertThat(record.key()).isEqualTo(tenantId.toString());
      assertThat(json.readTree(record.value()).path("eventId").asString())
          .isEqualTo(eventId.toString());
    }

    awaitStatus(eventId, "DEAD_LETTERED");
  }

  private void awaitPublished(UUID eventId) throws InterruptedException {
    awaitStatus(eventId, "PUBLISHED");
  }

  private void awaitStatus(UUID eventId, String expectedStatus) throws InterruptedException {
    for (int attempt = 0; attempt < 100; attempt++) {
      String status =
          jdbc.queryForObject(
              "SELECT status FROM platform.domain_event_outbox WHERE event_id = ?",
              String.class,
              eventId);
      if (expectedStatus.equals(status)) return;
      Thread.sleep(50);
    }
    throw new AssertionError("Outbox event was not marked " + expectedStatus);
  }
}
