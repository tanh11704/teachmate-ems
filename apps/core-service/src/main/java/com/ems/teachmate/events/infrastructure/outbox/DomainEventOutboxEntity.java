package com.ems.teachmate.events.infrastructure.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "domain_event_outbox", schema = "platform")
@Getter
@NoArgsConstructor
class DomainEventOutboxEntity {
  @Id
  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  @Column(nullable = false, length = 255)
  private String topic;

  @Column(name = "partition_key", nullable = false, length = 255)
  private String partitionKey;

  @Column(name = "event_type", nullable = false, length = 255)
  private String eventType;

  @Column(name = "tenant_id", nullable = false)
  private UUID tenantId;

  @Column(name = "aggregate_id", nullable = false)
  private UUID aggregateId;

  @Column(nullable = false, columnDefinition = "text")
  private String payload;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private OutboxStatus status;

  @Column(nullable = false)
  private int attempts;

  @Column(name = "next_attempt_at", nullable = false)
  private Instant nextAttemptAt;

  @Column(name = "last_error", length = 500)
  private String lastError;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "published_at")
  private Instant publishedAt;

  DomainEventOutboxEntity(
      UUID eventId,
      String topic,
      String partitionKey,
      String eventType,
      UUID tenantId,
      UUID aggregateId,
      String payload,
      Instant createdAt) {
    this.eventId = eventId;
    this.topic = topic;
    this.partitionKey = partitionKey;
    this.eventType = eventType;
    this.tenantId = tenantId;
    this.aggregateId = aggregateId;
    this.payload = payload;
    this.status = OutboxStatus.PENDING;
    this.attempts = 0;
    this.nextAttemptAt = createdAt;
    this.createdAt = createdAt;
  }

  void published(Instant at) {
    status = OutboxStatus.PUBLISHED;
    publishedAt = at;
    lastError = null;
  }

  void deadLettered(Instant at) {
    status = OutboxStatus.DEAD_LETTERED;
    publishedAt = at;
    lastError = null;
  }

  void retry(Instant at, String error) {
    attempts++;
    nextAttemptAt = at;
    lastError =
        error == null ? "Kafka publish failed" : error.substring(0, Math.min(500, error.length()));
  }
}
