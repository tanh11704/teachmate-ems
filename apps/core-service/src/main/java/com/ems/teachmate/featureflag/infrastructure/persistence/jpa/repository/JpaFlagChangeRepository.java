package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity.FlagChangeEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaFlagChangeRepository extends JpaRepository<FlagChangeEntity, UUID> {
  @Query(
      """
      SELECT c AS change, p.key AS flagKey FROM FlagChangeEntity c, FeatureFlagEntity p
      WHERE c.flagId = p.id AND (:flagKey IS NULL OR p.key = :flagKey)
        AND (cast(:cursorAt as timestamp) IS NULL OR c.changedAt < :cursorAt
          OR (c.changedAt = :cursorAt AND c.id < :cursorId))
      ORDER BY c.changedAt DESC, c.id DESC
      """)
  List<ChangeRow> findPage(String flagKey, Instant cursorAt, UUID cursorId, Pageable pageable);

  interface ChangeRow {
    FlagChangeEntity getChange();

    String getFlagKey();
  }
}
