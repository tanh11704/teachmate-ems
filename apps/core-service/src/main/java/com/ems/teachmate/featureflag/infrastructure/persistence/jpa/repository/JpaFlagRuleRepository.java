package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.featureflag.domain.model.FlagEnvironment;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity.FlagRuleEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaFlagRuleRepository extends JpaRepository<FlagRuleEntity, UUID> {
  List<FlagRuleEntity> findByFlagId(UUID flagId);

  @Query(
      "select r from FlagRuleEntity r where r.flagId=:flagId and r.environment=:environment and (r.tenantId=:tenantId or (r.tenantId is null and :tenantId is null))")
  Optional<FlagRuleEntity> findRule(UUID flagId, FlagEnvironment environment, UUID tenantId);
}
