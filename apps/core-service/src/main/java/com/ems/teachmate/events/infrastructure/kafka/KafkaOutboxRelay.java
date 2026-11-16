package com.ems.teachmate.events.infrastructure.kafka;

import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.BatchOutcome;
import com.ems.teachmate.events.infrastructure.outbox.DomainEventOutboxRelay.EventDeliveryException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.AuthenticationException;
import org.apache.kafka.common.errors.AuthorizationException;
import org.apache.kafka.common.errors.RetriableException;
import org.springframework.beans.factory.annotation.Autowired;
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
  private final Clock clock;
  private final Duration sendTimeout;
  private Instant pausedUntil = Instant.MIN;
  private int consecutiveOutages;

  @Autowired
  KafkaOutboxRelay(
      DomainEventOutboxRelay outbox,
      KafkaTemplate<String, String> kafka,
      @Value("${teachmate.events.kafka.dead-letter-topic}") String deadLetterTopic,
      @Value("${teachmate.events.kafka.batch-size}") int batchSize,
      @Value("${teachmate.events.kafka.max-attempts}") int maxAttempts,
      @Value("${teachmate.events.kafka.send-timeout}") Duration sendTimeout) {
    this(outbox, kafka, deadLetterTopic, batchSize, maxAttempts, sendTimeout, Clock.systemUTC());
  }

  KafkaOutboxRelay(
      DomainEventOutboxRelay outbox,
      KafkaTemplate<String, String> kafka,
      String deadLetterTopic,
      int batchSize,
      int maxAttempts,
      Duration sendTimeout,
      Clock clock) {
    this.clock = clock;
    this.sendTimeout = sendTimeout;
    this.outbox = outbox;
    this.kafka = kafka;
    this.deadLetterTopic = deadLetterTopic;
    this.batchSize = batchSize;
    this.maxAttempts = maxAttempts;
  }

  @Scheduled(fixedDelayString = "${teachmate.events.kafka.fixed-delay}")
  void publishPending() {
    Instant now = clock.instant();
    if (now.isBefore(pausedUntil)) return;
    BatchOutcome outcome = outbox.publishBatch(batchSize, maxAttempts, this::send, now);
    if (outcome.published() + outcome.deadLettered() > 0) {
      consecutiveOutages = 0;
      pausedUntil = Instant.MIN;
    }
    if (outcome.brokerUnavailable()) {
      long delaySeconds = Math.min(60, 2L << Math.min(consecutiveOutages, 5));
      consecutiveOutages = Math.min(5, consecutiveOutages + 1);
      pausedUntil = clock.instant().plusSeconds(delaySeconds);
    }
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
    if (deadLetter) {
      record.headers().add("dltReason", bytes(event.lastError() == null ? "" : event.lastError()));
      record.headers().add("attempts", bytes(Integer.toString(event.attempts())));
    }
    try {
      kafka.send(record).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (Exception exception) {
      for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
        if (cause instanceof InterruptedException) Thread.currentThread().interrupt();
      }
      throw new EventDeliveryException(exception, isBrokerUnavailable(exception));
    }
    log.info(
        "Published domain event eventId={} eventType={} topic={} deadLetter={}",
        event.eventId(),
        event.eventType(),
        topic,
        deadLetter);
  }

  static boolean isBrokerUnavailable(Throwable error) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      if (cause instanceof java.util.concurrent.TimeoutException
          || cause instanceof RetriableException
          || cause instanceof AuthenticationException
          || cause instanceof AuthorizationException
          || cause instanceof InterruptedException) return true;
    }
    return false;
  }

  private static byte[] bytes(String value) {
    return value.getBytes(StandardCharsets.UTF_8);
  }
}
