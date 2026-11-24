package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.PlanEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaPlanRepository extends JpaRepository<PlanEntity, UUID> {
  @EntityGraph(attributePaths = {"versions.enabledFeatures", "versions.quotas"})
  Optional<PlanEntity> findByCode(String code);

  @Override
  @EntityGraph(attributePaths = {"versions.enabledFeatures", "versions.quotas"})
  Optional<PlanEntity> findById(UUID id);

  @Override
  @EntityGraph(attributePaths = {"versions.enabledFeatures", "versions.quotas"})
  List<PlanEntity> findAll();
}
