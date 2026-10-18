package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.PolicySnapshotEntity;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PolicySnapshotRepository extends JpaRepository<PolicySnapshotEntity, UUID> {
  Optional<PolicySnapshotEntity> findByWorkspaceIdAndAssessmentIdAndVersion(
      UUID workspaceId, UUID assessmentId, int version);

  @Query(
      """
      select s from PolicySnapshotEntity s
      join AssessmentEntity a
        on a.id = s.assessmentId and a.workspaceId = s.workspaceId and a.currentVersion = s.version
      where a.workspaceId = :workspaceId and a.id in :assessmentIds
      """)
  List<PolicySnapshotEntity> findCurrent(UUID workspaceId, Collection<UUID> assessmentIds);
}
