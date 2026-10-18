package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentEntity;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentRepository extends JpaRepository<AssessmentEntity, UUID> {
  List<AssessmentEntity> findByWorkspaceIdOrderByTitleAsc(UUID workspaceId);

  Optional<AssessmentEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from AssessmentEntity a where a.id = :id and a.workspaceId = :workspaceId")
  Optional<AssessmentEntity> findLocked(UUID id, UUID workspaceId);

  // A concurrent insert of the same ID waits for the other transaction, so a lost race is
  // reported as 0 rows instead of aborting this transaction with a unique violation.
  @Modifying
  @Query(
      value =
          """
          INSERT INTO assessment.assessments (id, workspace_id, title, current_version)
          VALUES (:id, :workspaceId, :title, :version)
          ON CONFLICT (id) DO NOTHING
          """,
      nativeQuery = true)
  int insertIfAbsent(UUID id, UUID workspaceId, String title, int version);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update AssessmentEntity a set a.title = :title, a.currentVersion = :version
      where a.id = :id and a.workspaceId = :workspaceId and a.currentVersion = :previousVersion
      """)
  int advance(UUID id, UUID workspaceId, String title, int version, int previousVersion);
}
