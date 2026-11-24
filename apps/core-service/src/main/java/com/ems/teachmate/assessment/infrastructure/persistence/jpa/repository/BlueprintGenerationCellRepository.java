package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.BlueprintGenerationCellEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface BlueprintGenerationCellRepository
    extends JpaRepository<BlueprintGenerationCellEntity, BlueprintGenerationCellEntity.Key> {
  @Query(
      "select e from BlueprintGenerationCellEntity e where e.generationId = :generationId and exists (select g.id from BlueprintGenerationEntity g where g.id = e.generationId and g.workspaceId = :workspaceId) order by e.position")
  List<BlueprintGenerationCellEntity> findRows(UUID workspaceId, UUID generationId);
}
