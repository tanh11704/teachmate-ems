package com.ems.teachmate.featureflag.application.port.out;

import com.ems.teachmate.featureflag.domain.model.FlagEnvironment;

public interface FlagEnvironmentProvider {
  FlagEnvironment parsedEnvironment();
}
