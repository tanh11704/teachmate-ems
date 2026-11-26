package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentAssignmentConceptEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentAssignmentConceptRepository
    extends JpaRepository<
        AssessmentAssignmentConceptEntity, AssessmentAssignmentConceptEntity.Key> {
  List<AssessmentAssignmentConceptEntity>
      findByWorkspaceIdAndAssignmentIdInOrderByAssignmentIdAscPositionAsc(
          UUID workspaceId, Collection<UUID> assignmentIds);

  List<AssessmentAssignmentConceptEntity> findByWorkspaceIdAndAssignmentIdOrderByPosition(
      UUID workspaceId, UUID assignmentId);
}
