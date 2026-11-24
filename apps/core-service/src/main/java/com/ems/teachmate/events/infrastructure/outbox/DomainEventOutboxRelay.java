package com.ems.teachmate.events.infrastructure.outbox;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class DomainEventOutboxRelay {
  private final JpaDomainEventOutboxRepository repository;

  @Transactional
  public BatchOutcome publishBatch(
      int batchSize, int maxAttempts, EventSender sender, Instant now) {
    int published = 0;
    int deadLettered = 0;
    int failed = 0;
    boolean brokerUnavailable = false;
    for (DomainEventOutboxEntity entity : repository.lockPendingBatch(now, batchSize)) {
      boolean deadLetter = entity.getStatus() == OutboxStatus.FAILED;
      try {
        sender.send(PendingEvent.from(entity), deadLetter);
        if (deadLetter) {
          entity.deadLettered(now);
          deadLettered++;
        } else {
          entity.published(now);
          published++;
        }
      } catch (Exception exception) {
        failed++;
        boolean unavailable =
            exception instanceof EventDeliveryException delivery && delivery.brokerUnavailable();
        if (exception instanceof InterruptedException) {
          Thread.currentThread().interrupt();
          unavailable = true;
        }
        String error = exception.getClass().getSimpleName() + ": " + exception.getMessage();
        if (deadLetter) entity.deadLetterFailed(now, error);
        else if (unavailable) entity.brokerUnavailable(error);
        else entity.rejected(now, error, maxAttempts);
        log.warn(
            "Domain event publish failed eventId={} eventType={} attempts={}",
            entity.getEventId(),
            entity.getEventType(),
            entity.getAttempts());
        if (unavailable) {
          brokerUnavailable = true;
          break;
        }
      }
    }
    return new BatchOutcome(published, deadLettered, failed, brokerUnavailable);
  }

  public record BatchOutcome(
      int published, int deadLettered, int failed, boolean brokerUnavailable) {}

  public static final class EventDeliveryException extends Exception {
    private final boolean brokerUnavailable;

    public EventDeliveryException(Throwable cause, boolean brokerUnavailable) {
      super(cause);
      this.brokerUnavailable = brokerUnavailable;
    }

    public boolean brokerUnavailable() {
      return brokerUnavailable;
    }
  }

  @FunctionalInterface
  public interface EventSender {
    void send(PendingEvent event, boolean deadLetter) throws Exception;
  }

  public record PendingEvent(
      UUID eventId,
      String topic,
      String partitionKey,
      String eventType,
      UUID tenantId,
      UUID aggregateId,
      String payload,
      String correlationId,
      int attempts,
      String lastError) {
    static PendingEvent from(DomainEventOutboxEntity entity) {
      return new PendingEvent(
          entity.getEventId(),
          entity.getTopic(),
          entity.getPartitionKey(),
          entity.getEventType(),
          entity.getTenantId(),
          entity.getAggregateId(),
          entity.getPayload(),
          entity.getCorrelationId(),
          entity.getAttempts(),
          entity.getLastError());
    }
  }
}
