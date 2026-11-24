package com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.DefaultPlanEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaDefaultPlanRepository extends JpaRepository<DefaultPlanEntity, String> {
  @Query(
      "select d.subscriberKind, p.code from DefaultPlanEntity d, PlanEntity p where d.planId = p.id")
  List<Object[]> codes();
}
