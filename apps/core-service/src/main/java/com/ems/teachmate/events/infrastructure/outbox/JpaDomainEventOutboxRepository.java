package com.ems.teachmate.events.infrastructure.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface JpaDomainEventOutboxRepository extends JpaRepository<DomainEventOutboxEntity, UUID> {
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
