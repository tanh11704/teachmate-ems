package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentEntity;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentRepository extends JpaRepository<AssessmentEntity, UUID> {
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          "UPDATE assessment.assessments SET status='PUBLISHED' WHERE workspace_id=:workspaceId AND id=:id",
      nativeQuery = true)
  int markPublished(UUID workspaceId, UUID id);

  @Query(
      value =
          """
          SELECT * FROM assessment.assessments WHERE workspace_id = :workspaceId
          ORDER BY title, id LIMIT :limit
          """,
      nativeQuery = true)
  List<AssessmentEntity> findFirstPage(UUID workspaceId, int limit);

  @Query(
      value =
          """
          SELECT * FROM assessment.assessments
          WHERE workspace_id = :workspaceId AND (title, id) > (:title, :id)
          ORDER BY title, id LIMIT :limit
          """,
      nativeQuery = true)
  List<AssessmentEntity> findPageAfter(UUID workspaceId, String title, UUID id, int limit);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update AssessmentEntity a set a.itemsVersion = :version where a.id = :id and a.workspaceId = :workspaceId and a.itemsVersion = :previousVersion")
  int advanceItems(UUID id, UUID workspaceId, int version, int previousVersion);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update AssessmentEntity a set a.blueprintVersion = :next where a.id = :id and a.workspaceId = :workspaceId and a.blueprintVersion = :previous")
  int advanceBlueprint(UUID id, UUID workspaceId, int next, int previous);

  Optional<AssessmentEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from AssessmentEntity a where a.id = :id and a.workspaceId = :workspaceId")
  Optional<AssessmentEntity> findLocked(UUID id, UUID workspaceId);

  @Query(
      value =
          """
      SELECT id FROM assessment.assessments WHERE workspace_id = :workspaceId AND id = :id FOR SHARE
      """,
      nativeQuery = true)
  Optional<UUID> findIdForShare(UUID workspaceId, UUID id);

  // A concurrent insert of the same ID waits for the other transaction, so a lost race is
  // reported as 0 rows instead of aborting this transaction with a unique violation.
  // Cover both the primary key and UNIQUE (workspace_id, id): targeting only the primary
  // key can still raise a violation of the composite unique index during a concurrent insert.
  @Modifying
  @Query(
      value =
          """
          INSERT INTO assessment.assessments (id, workspace_id, title, type, status, owner_id, current_version)
          VALUES (:id, :workspaceId, :title, :type, :status, :ownerId, :version)
          ON CONFLICT DO NOTHING
          """,
      nativeQuery = true)
  int insertIfAbsent(
      UUID id,
      UUID workspaceId,
      String title,
      String type,
      String status,
      UUID ownerId,
      int version);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update AssessmentEntity a set a.title = :title, a.type = :type, a.currentVersion = :version
      where a.id = :id and a.workspaceId = :workspaceId and a.currentVersion = :previousVersion
      """)
  int advance(
      UUID id,
      UUID workspaceId,
      String title,
      AssessmentType type,
      int version,
      int previousVersion);
}
