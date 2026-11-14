package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.BlueprintGenerationItemEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface BlueprintGenerationItemRepository
    extends JpaRepository<BlueprintGenerationItemEntity, BlueprintGenerationItemEntity.Key> {
  @Query(
      "select e from BlueprintGenerationItemEntity e where e.generationId = :generationId and exists (select g.id from BlueprintGenerationEntity g where g.id = e.generationId and g.workspaceId = :workspaceId) order by e.position")
  List<BlueprintGenerationItemEntity> findRows(UUID workspaceId, UUID generationId);
}
