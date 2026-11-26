package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentAssignmentEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentAssignmentRepository
    extends JpaRepository<AssessmentAssignmentEntity, UUID> {
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(CAST(:id AS text), 0))",
      nativeQuery = true)
  int lockId(UUID id);

  Optional<AssessmentAssignmentEntity> findByWorkspaceIdAndId(UUID workspaceId, UUID id);

  boolean existsByIdAndWorkspaceIdNot(UUID id, UUID workspaceId);

  List<AssessmentAssignmentEntity> findByWorkspaceIdAndAssessmentIdOrderByAssignedAtDesc(
      UUID workspaceId, UUID assessmentId);

  @Query(
      "select a from AssessmentAssignmentEntity a where a.id=:assignmentId and exists (select r.studentId from AssessmentAssignmentRecipientEntity r where r.workspaceId=a.workspaceId and r.assignmentId=a.id and r.studentId=:studentId)")
  Optional<AssessmentAssignmentEntity> findRecipient(UUID studentId, UUID assignmentId);
}
