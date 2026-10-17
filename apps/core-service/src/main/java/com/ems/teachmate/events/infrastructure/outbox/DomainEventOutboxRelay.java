package com.ems.teachmate.events.infrastructure.outbox;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
  public void publishBatch(int batchSize, int maxAttempts, EventSender sender, Instant now) {
    for (DomainEventOutboxEntity entity : repository.lockPendingBatch(now, batchSize)) {
      boolean deadLetter = entity.getAttempts() >= maxAttempts;
      try {
        sender.send(PendingEvent.from(entity), deadLetter);
        if (deadLetter) entity.deadLettered(now);
        else entity.published(now);
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
        entity.retry(nextAttempt(now, entity.getAttempts()), exception.getClass().getSimpleName());
        return;
      } catch (Exception exception) {
        entity.retry(nextAttempt(now, entity.getAttempts()), exception.getClass().getSimpleName());
        log.warn(
            "Domain event publish failed eventId={} eventType={} attempts={}",
            entity.getEventId(),
            entity.getEventType(),
            entity.getAttempts());
      }
    }
  }

  private static Instant nextAttempt(Instant now, int attempts) {
    long delaySeconds = Math.min(300, 1L << Math.min(attempts, 8));
    return now.plus(delaySeconds, ChronoUnit.SECONDS);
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
      String payload) {
    static PendingEvent from(DomainEventOutboxEntity entity) {
      return new PendingEvent(
          entity.getEventId(),
          entity.getTopic(),
          entity.getPartitionKey(),
          entity.getEventType(),
          entity.getTenantId(),
          entity.getAggregateId(),
          entity.getPayload());
    }
  }
}
