package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentBlueprintEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentBlueprintRepository
    extends JpaRepository<AssessmentBlueprintEntity, AssessmentBlueprintEntity.Key> {
  Optional<AssessmentBlueprintEntity> findByWorkspaceIdAndAssessmentIdAndVersion(
      UUID workspaceId, UUID assessmentId, int version);
}
