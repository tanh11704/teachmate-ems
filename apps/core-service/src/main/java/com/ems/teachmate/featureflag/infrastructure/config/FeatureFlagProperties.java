package com.ems.teachmate.featureflag.infrastructure.config;

import com.ems.teachmate.featureflag.domain.model.FlagEnvironment;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties("teachmate.feature-flags")
public class FeatureFlagProperties
    implements com.ems.teachmate.featureflag.application.port.out.FlagEnvironmentProvider {
  private String environment;

  public String getEnvironment() {
    return environment;
  }

  public void setEnvironment(String environment) {
    this.environment = environment;
  }

  public FlagEnvironment parsedEnvironment() {
    try {
      return FlagEnvironment.valueOf(environment == null ? "" : environment.trim());
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
