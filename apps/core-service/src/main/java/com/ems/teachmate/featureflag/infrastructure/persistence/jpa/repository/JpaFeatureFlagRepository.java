package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity.FeatureFlagEntity;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaFeatureFlagRepository extends JpaRepository<FeatureFlagEntity, UUID> {
  Optional<FeatureFlagEntity> findByKey(String key);

  @Modifying
  @Query(
      "update FeatureFlagEntity f set f.revision=f.revision+1 where f.id=:id and f.revision=:revision")
  int bumpRevision(UUID id, int revision);
}
