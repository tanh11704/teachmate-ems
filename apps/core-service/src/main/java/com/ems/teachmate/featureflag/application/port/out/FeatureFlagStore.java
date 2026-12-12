package com.ems.teachmate.featureflag.application.port.out;

import com.ems.teachmate.featureflag.domain.model.*;
import java.util.*;

public interface FeatureFlagStore {
  List<FeatureFlag> findAll();

  Optional<FeatureFlag> findByKey(FlagKey key);

  boolean readEnabled(FlagKey key, FlagEnvironment environment, UUID tenantId);

  void insert(FeatureFlag flag);

  void bumpRevision(UUID id, int expectedRevision);

  void saveRule(UUID flagId, FlagRule rule);

  void deleteRule(UUID flagId, FlagEnvironment environment, UUID tenantId);
}
