package com.ems.teachmate.featureflag.application.port.out;

import com.ems.teachmate.featureflag.application.query.*;
import com.ems.teachmate.featureflag.domain.model.*;
import java.time.Instant;
import java.util.*;

public interface FeatureFlagChangeLog {
  void record(
      UUID flagId,
      UUID actor,
      FeatureFlagChangeType type,
      FlagEnvironment environment,
      UUID tenantId,
      Map<String, Object> previous,
      Map<String, Object> next,
      String reason,
      Instant at);

  FlagChangePage find(FlagKey key, int limit, FlagChangeCursor cursor);
}
