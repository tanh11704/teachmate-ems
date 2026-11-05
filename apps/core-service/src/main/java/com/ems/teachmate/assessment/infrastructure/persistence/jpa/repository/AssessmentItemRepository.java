package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentItemEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentItemRepository
    extends JpaRepository<AssessmentItemEntity, AssessmentItemEntity.Key> {
  List<AssessmentItemEntity> findByWorkspaceIdAndAssessmentIdOrderByPosition(
      UUID workspaceId, UUID assessmentId);

  @Modifying
  @Query(
      value =
          "DELETE FROM assessment.assessment_items WHERE workspace_id = :workspaceId AND assessment_id = :assessmentId",
      nativeQuery = true)
  void deleteItems(UUID workspaceId, UUID assessmentId);
}
