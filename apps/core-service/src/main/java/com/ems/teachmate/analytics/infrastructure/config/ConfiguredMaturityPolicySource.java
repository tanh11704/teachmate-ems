package com.ems.teachmate.analytics.infrastructure.config;

import com.ems.teachmate.analytics.application.port.out.MaturityPolicySource;
import com.ems.teachmate.analytics.domain.model.MaturityPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(StudentTwinPolicyProperties.class)
class ConfiguredMaturityPolicySource implements MaturityPolicySource {
  private final MaturityPolicy policy;

  ConfiguredMaturityPolicySource(StudentTwinPolicyProperties settings) {
    boolean any =
        settings.emergingMinAttempts() != null
            || settings.emergingMinValidItems() != null
            || settings.establishedMinAttempts() != null
            || settings.establishedMinValidItems() != null
            || settings.maxEvidenceAge() != null;
    policy =
        any
            ? new MaturityPolicy(
                settings.version(),
                true,
                settings.emergingMinAttempts(),
                settings.emergingMinValidItems(),
                settings.establishedMinAttempts(),
                settings.establishedMinValidItems(),
                settings.maxEvidenceAge())
            : MaturityPolicy.unconfigured(settings.version());
  }

  @Override
  public MaturityPolicy current() {
    return policy;
  }
}
