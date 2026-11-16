package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentPublicationEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentPublicationRepository
    extends JpaRepository<AssessmentPublicationEntity, UUID> {
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(CAST(:id AS text), 0))",
      nativeQuery = true)
  int lockId(UUID id);

  Optional<AssessmentPublicationEntity> findByWorkspaceIdAndId(UUID workspaceId, UUID id);

  Optional<AssessmentPublicationEntity>
      findByWorkspaceIdAndAssessmentIdAndPolicyVersionAndItemsVersion(
          UUID workspaceId, UUID assessmentId, int policyVersion, int itemsVersion);

  Optional<AssessmentPublicationEntity>
      findFirstByWorkspaceIdAndAssessmentIdOrderByRevisionNumberDesc(
          UUID workspaceId, UUID assessmentId);

  boolean existsByIdAndWorkspaceIdNot(UUID id, UUID workspaceId);
}
