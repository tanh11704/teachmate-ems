package com.ems.teachmate.events.infrastructure.kafka;

import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "teachmate.events.kafka.enabled", havingValue = "true")
class KafkaOutboxRelay {
  private final DomainEventOutboxRelay outbox;
  private final KafkaTemplate<String, String> kafka;
  private final String deadLetterTopic;
  private final int batchSize;
  private final int maxAttempts;
  private final Clock clock = Clock.systemUTC();

  KafkaOutboxRelay(
      DomainEventOutboxRelay outbox,
      KafkaTemplate<String, String> kafka,
      @Value("${teachmate.events.kafka.dead-letter-topic}") String deadLetterTopic,
      @Value("${teachmate.events.kafka.batch-size}") int batchSize,
      @Value("${teachmate.events.kafka.max-attempts}") int maxAttempts) {
    this.outbox = outbox;
    this.kafka = kafka;
    this.deadLetterTopic = deadLetterTopic;
    this.batchSize = batchSize;
    this.maxAttempts = maxAttempts;
  }

  @Scheduled(fixedDelayString = "${teachmate.events.kafka.fixed-delay}")
  void publishPending() {
    outbox.publishBatch(batchSize, maxAttempts, this::send, clock.instant());
  }

  private void send(DomainEventOutboxRelay.PendingEvent event, boolean deadLetter)
      throws Exception {
    String topic = deadLetter ? deadLetterTopic : event.topic();
    ProducerRecord<String, String> record =
        new ProducerRecord<String, String>(topic, event.partitionKey(), event.payload());
    record
        .headers()
        .add("eventId", bytes(event.eventId().toString()))
        .add("eventType", bytes(event.eventType()))
        .add("tenantId", bytes(event.tenantId().toString()))
        .add("aggregateId", bytes(event.aggregateId().toString()));
    if (event.correlationId() != null)
      record.headers().add("correlationId", bytes(event.correlationId()));
    kafka.send(record).get(10, TimeUnit.SECONDS);
    log.info(
        "Published domain event eventId={} eventType={} topic={} deadLetter={}",
        event.eventId(),
        event.eventType(),
        topic,
        deadLetter);
  }

  private static byte[] bytes(String value) {
    return value.getBytes(StandardCharsets.UTF_8);
  }
}
