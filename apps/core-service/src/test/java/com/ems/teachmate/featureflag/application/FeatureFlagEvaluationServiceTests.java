package com.ems.teachmate.featureflag.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.featureflag.application.port.out.*;
import com.ems.teachmate.featureflag.application.service.FeatureFlagEvaluationService;
import com.ems.teachmate.featureflag.domain.model.*;
import com.ems.teachmate.featureflag.infrastructure.config.FeatureFlagProperties;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class FeatureFlagEvaluationServiceTests {
  @Test
  void safeEnvironmentAndInvalidOrUnknownKey() {
    FeatureFlagStore store = mock(FeatureFlagStore.class);
    FeatureFlagProperties props = new FeatureFlagProperties();
    FeatureFlagEvaluationService service = new FeatureFlagEvaluationService(store, props);
    for (String env : List.of("", "bad")) {
      props.setEnvironment(env);
      assertThat(service.evaluate("TEST_FLAG", null).source())
          .isEqualTo(EvaluationSource.FAIL_SAFE);
    }
    verifyNoInteractions(store);
    props.setEnvironment("TEST");
    assertThat(service.isEnabled("bad", null)).isFalse();
    when(store.findByKey(new FlagKey("TEST_FLAG"))).thenReturn(Optional.empty());
    assertThat(service.evaluate("TEST_FLAG", null).source()).isEqualTo(EvaluationSource.FAIL_SAFE);
  }

  @Test
  void readsEveryTimeAndUsesIsolatedLastGoodOnlyOnError() {
    FeatureFlagStore store = mock(FeatureFlagStore.class);
    FeatureFlagProperties props = new FeatureFlagProperties();
    props.setEnvironment("TEST");
    FeatureFlagEvaluationService service = new FeatureFlagEvaluationService(store, props);
    FeatureFlag off =
        FeatureFlag.create(
            UUID.randomUUID(),
            new FlagKey("TEST_FLAG"),
            "Test",
            null,
            UUID.randomUUID(),
            Instant.now());
    FeatureFlag on =
        off.withRule(1, FlagEnvironment.TEST, null, FlagState.ON, off.createdBy(), Instant.now());
    when(store.findByKey(off.key()))
        .thenReturn(Optional.of(off), Optional.of(on))
        .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("test"));
    assertThat(service.isEnabled("TEST_FLAG", null)).isFalse();
    assertThat(service.isEnabled("TEST_FLAG", null)).isTrue();
    assertThat(service.isEnabled("TEST_FLAG", null)).isTrue();
    when(store.readEnabled(off.key(), FlagEnvironment.TEST, null))
        .thenReturn(true)
        .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("test"));
    assertThat(service.isEnabledWithoutFallback("TEST_FLAG", null)).isTrue();
    assertThat(service.isEnabledWithoutFallback("TEST_FLAG", null)).isFalse();
    assertThat(service.evaluate("TEST_FLAG", UUID.randomUUID()).source())
        .isEqualTo(EvaluationSource.FAIL_SAFE);
    props.setEnvironment("DEMO");
    assertThat(service.isEnabled("TEST_FLAG", null)).isFalse();
    props.setEnvironment("");
    assertThat(service.isEnabled("TEST_FLAG", null)).isFalse();
  }
}
