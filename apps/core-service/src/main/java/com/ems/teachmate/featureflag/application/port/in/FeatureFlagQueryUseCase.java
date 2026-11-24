package com.ems.teachmate.featureflag.application.port.in;

import com.ems.teachmate.featureflag.domain.model.FlagEvaluation;
import java.util.UUID;

public interface FeatureFlagQueryUseCase {
  boolean isEnabled(String key, UUID tenantId);

  FlagEvaluation evaluate(String key, UUID tenantId);
}
