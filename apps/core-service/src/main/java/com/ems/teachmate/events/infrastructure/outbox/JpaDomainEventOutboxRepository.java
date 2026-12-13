package com.ems.teachmate.events.infrastructure.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaDomainEventOutboxRepository extends JpaRepository<DomainEventOutboxEntity, UUID> {
  @Modifying
  @Query(
      value =
          """
          INSERT INTO platform.domain_event_outbox
              (event_id, topic, partition_key, event_type, tenant_id, aggregate_id, payload,
               status, attempts, next_attempt_at, created_at, correlation_id)
          VALUES (:id, :topic, :partition, :type, :tenant, :aggregate, :payload,
                  'PENDING', 0, :occurredAt, :occurredAt, :correlation)
          ON CONFLICT (event_id) DO NOTHING
          """,
      nativeQuery = true)
  int insertIfAbsent(
      @Param("id") UUID eventId,
      @Param("topic") String topic,
      @Param("partition") String partitionKey,
      @Param("type") String eventType,
      @Param("tenant") UUID tenantId,
      @Param("aggregate") UUID aggregateId,
      @Param("payload") String payload,
      @Param("occurredAt") Instant occurredAt,
      @Param("correlation") String correlationId);

  @Query(
      value =
          """
          SELECT * FROM platform.domain_event_outbox
          WHERE status IN ('PENDING', 'FAILED') AND next_attempt_at <= :now
          ORDER BY created_at
          LIMIT :batchSize
          FOR UPDATE SKIP LOCKED
          """,
      nativeQuery = true)
  List<DomainEventOutboxEntity> lockPendingBatch(
      @Param("now") Instant now, @Param("batchSize") int batchSize);
}
