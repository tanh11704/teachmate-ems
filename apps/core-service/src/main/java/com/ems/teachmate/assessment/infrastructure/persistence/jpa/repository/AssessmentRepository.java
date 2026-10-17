package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentEntity;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface AssessmentRepository extends JpaRepository<AssessmentEntity, UUID> {
  List<AssessmentEntity> findByWorkspaceIdOrderByTitleAsc(UUID workspaceId);

  Optional<AssessmentEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from AssessmentEntity a where a.id = :id and a.workspaceId = :workspaceId")
  Optional<AssessmentEntity> findLocked(UUID id, UUID workspaceId);
}
