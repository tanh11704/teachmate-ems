package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccessControlChangeEntity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaAccessControlChangeRepository
    extends JpaRepository<AccessControlChangeEntity, UUID> {
  @Query(
      """
      SELECT c FROM AccessControlChangeEntity c
      WHERE (:accountId IS NULL OR c.targetAccountId = :accountId)
        AND (:roleCode IS NULL OR c.roleCode = :roleCode)
        AND (cast(:cursorAt as timestamp) IS NULL OR c.changedAt < :cursorAt OR (c.changedAt = :cursorAt AND c.id < :cursorId))
      ORDER BY c.changedAt DESC, c.id DESC
      """)
  List<AccessControlChangeEntity> findPage(
      UUID accountId, String roleCode, Instant cursorAt, UUID cursorId, Pageable pageable);
}
