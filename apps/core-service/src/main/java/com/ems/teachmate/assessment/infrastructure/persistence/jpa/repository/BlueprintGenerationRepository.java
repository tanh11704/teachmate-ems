package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.BlueprintGenerationEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface BlueprintGenerationRepository
    extends JpaRepository<BlueprintGenerationEntity, UUID> {
  // Serialize a client UUID across assessments/workspaces before looking it up or inserting it.
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(CAST(:id AS text), 0))",
      nativeQuery = true)
  int lockGenerationId(UUID id);

  Optional<BlueprintGenerationEntity> findByWorkspaceIdAndId(UUID workspaceId, UUID id);

  Optional<BlueprintGenerationEntity>
      findFirstByWorkspaceIdAndAssessmentIdOrderByGeneratedAtDescIdDesc(
          UUID workspaceId, UUID assessmentId);

  boolean existsByIdAndWorkspaceIdNot(UUID id, UUID workspaceId);
}
