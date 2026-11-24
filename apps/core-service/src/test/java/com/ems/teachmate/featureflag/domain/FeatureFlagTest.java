package com.ems.teachmate.featureflag.domain;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.featureflag.domain.exception.*;
import com.ems.teachmate.featureflag.domain.model.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class FeatureFlagTest {
  @Test
  void defaultPrecedenceInheritanceAndRevision() {
    UUID actor = UUID.randomUUID(), tenant = UUID.randomUUID();
    Instant now = Instant.now();
    FeatureFlag original =
        FeatureFlag.create(
            UUID.randomUUID(), new FlagKey("TEST_FLAG"), "Thử nghiệm", null, actor, now);
    assertThat(original.rules()).isEmpty();
    assertThat(original.evaluate(FlagEnvironment.TEST, tenant).source())
        .isEqualTo(EvaluationSource.DEFAULT_OFF);
    assertThat(original.evaluate(FlagEnvironment.TEST, tenant).enabled()).isFalse();
    FeatureFlag env = original.withRule(1, FlagEnvironment.TEST, null, FlagState.ON, actor, now);
    FeatureFlag override = env.withRule(2, FlagEnvironment.TEST, tenant, FlagState.OFF, actor, now);
    assertThat(override.evaluate(FlagEnvironment.TEST, tenant).enabled()).isFalse();
    assertThat(override.evaluate(FlagEnvironment.TEST, tenant).source())
        .isEqualTo(EvaluationSource.TENANT_RULE);
    assertThat(override.evaluate(FlagEnvironment.TEST, UUID.randomUUID()).enabled()).isTrue();
    assertThat(override.evaluate(FlagEnvironment.PRODUCTION, tenant).enabled()).isFalse();
    assertThat(
            override
                .withRule(3, FlagEnvironment.TEST, tenant, FlagState.INHERIT, actor, now)
                .evaluate(FlagEnvironment.TEST, tenant)
                .source())
        .isEqualTo(EvaluationSource.ENVIRONMENT_RULE);
    assertThatThrownBy(() -> env.withRule(1, FlagEnvironment.TEST, null, FlagState.OFF, actor, now))
        .isInstanceOf(FeatureFlagConflictException.class);
    assertThatThrownBy(
            () -> original.withRule(1, FlagEnvironment.TEST, null, FlagState.INHERIT, actor, now))
        .isInstanceOf(InvalidFlagRuleException.class);
  }

  @Test
  void invalidKeys() {
    for (String key : List.of("ab", "AB", "1_TEST", "aBC", "ABC-D", "A".repeat(65)))
      assertThatThrownBy(() -> new FlagKey(key)).isInstanceOf(InvalidFlagKeyException.class);
    assertThatThrownBy(() -> new FlagKey(null)).isInstanceOf(InvalidFlagKeyException.class);
  }
}
