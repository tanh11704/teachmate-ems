package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentBlueprintCellEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentBlueprintCellRepository
    extends JpaRepository<AssessmentBlueprintCellEntity, AssessmentBlueprintCellEntity.Key> {
  List<AssessmentBlueprintCellEntity>
      findByWorkspaceIdAndAssessmentIdAndBlueprintVersionOrderByPosition(
          UUID workspaceId, UUID assessmentId, int blueprintVersion);
}
