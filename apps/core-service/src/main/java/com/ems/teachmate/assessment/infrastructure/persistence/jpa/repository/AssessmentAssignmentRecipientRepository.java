package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentAssignmentRecipientEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentAssignmentRecipientRepository
    extends JpaRepository<
        AssessmentAssignmentRecipientEntity, AssessmentAssignmentRecipientEntity.Key> {
  List<AssessmentAssignmentRecipientEntity>
      findByWorkspaceIdAndAssignmentIdInOrderByAssignmentIdAscPositionAsc(
          UUID workspaceId, Collection<UUID> assignmentIds);

  List<AssessmentAssignmentRecipientEntity> findByWorkspaceIdAndAssignmentIdOrderByPosition(
      UUID workspaceId, UUID assignmentId);

  @Query(
      "select r.studentId from AssessmentAssignmentRecipientEntity r where r.workspaceId=:workspaceId and r.assessmentId=:assessmentId and r.studentId in :studentIds")
  Set<UUID> existingRecipients(UUID workspaceId, UUID assessmentId, Collection<UUID> studentIds);
}
