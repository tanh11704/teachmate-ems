package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.PlanChangeEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaPlanChangeRepository extends JpaRepository<PlanChangeEntity, UUID> {
  @Query(
      """
      SELECT c AS change, p.code AS planCode FROM PlanChangeEntity c, PlanEntity p
      WHERE c.planId = p.id AND (:planCode IS NULL OR p.code = :planCode)
        AND (cast(:cursorAt as timestamp) IS NULL OR c.changedAt < :cursorAt
          OR (c.changedAt = :cursorAt AND c.id < :cursorId))
      ORDER BY c.changedAt DESC, c.id DESC
      """)
  List<ChangeRow> findPage(String planCode, Instant cursorAt, UUID cursorId, Pageable pageable);

  interface ChangeRow {
    PlanChangeEntity getChange();

    String getPlanCode();
  }
}
