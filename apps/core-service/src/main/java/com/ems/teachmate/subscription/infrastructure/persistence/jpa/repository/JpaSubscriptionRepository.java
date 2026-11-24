package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.SubscriptionEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaSubscriptionRepository extends JpaRepository<SubscriptionEntity, UUID> {
  @Query(
      "select s from SubscriptionEntity s where s.workspaceId=:id and s.status in ('TRIAL','ACTIVE','PAUSED')")
  Optional<SubscriptionEntity> findOpen(@Param("id") UUID workspaceId);

  List<SubscriptionEntity> findByWorkspaceIdOrderByCreatedAtDescIdDesc(UUID workspaceId);

  @Query(
      "select s.id from SubscriptionEntity s where s.status in ('TRIAL','ACTIVE','PAUSED') and s.termEndsAt<=:at order by s.termEndsAt, s.id")
  List<UUID> findEnded(@Param("at") Instant at, Pageable page);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      """
      update SubscriptionEntity s set s.status=:#{#s.status}, s.termStartsAt=:#{#s.termStartsAt},
      s.termEndsAt=:#{#s.termEndsAt}, s.endedAt=:#{#s.endedAt}, s.revision=:#{#s.revision},
      s.updatedAt=:#{#s.updatedAt} where s.id=:#{#s.id} and s.revision=:expected
      """)
  int updateRevision(@Param("s") SubscriptionEntity value, @Param("expected") int expectedRevision);
}
