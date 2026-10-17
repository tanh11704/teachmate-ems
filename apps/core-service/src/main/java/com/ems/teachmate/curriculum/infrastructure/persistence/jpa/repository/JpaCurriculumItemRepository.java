package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumItemEntity;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaCurriculumItemRepository extends JpaRepository<CurriculumItemEntity, UUID> {
  long countByCurriculumIdAndIdIn(UUID curriculumId, Set<UUID> ids);
}
