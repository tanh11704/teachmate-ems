package com.ems.teachmate.featureflag.application.port.in;

import com.ems.teachmate.featureflag.application.command.*;
import com.ems.teachmate.featureflag.application.query.*;
import com.ems.teachmate.featureflag.domain.model.*;
import java.util.*;

public interface FeatureFlagAdministrationUseCase {
  List<FeatureFlag> list();

  FeatureFlag get(FlagKey key);

  FeatureFlag create(CreateFeatureFlagCommand command);

  FeatureFlag setRule(SetFlagRuleCommand command);

  FlagChangePage changes(FlagKey key, int limit, FlagChangeCursor cursor);

  FlagEvaluation evaluate(String key, UUID tenantId);

  FlagEnvironment currentEnvironment();
}
