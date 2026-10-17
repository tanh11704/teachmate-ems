package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.PolicySnapshotEntity;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicySnapshotRepository extends JpaRepository<PolicySnapshotEntity, UUID> {
  Optional<PolicySnapshotEntity> findByWorkspaceIdAndAssessmentIdAndVersion(
      UUID workspaceId, UUID assessmentId, int version);
}
