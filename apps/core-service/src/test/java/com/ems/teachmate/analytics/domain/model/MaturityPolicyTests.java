package com.ems.teachmate.analytics.domain.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class MaturityPolicyTests {
  private static final String TEST_POLICY_NOT_D13 = "test-only";

  @Test
  void rejectsIncompleteConfiguration() {
    assertThatThrownBy(
            () -> new MaturityPolicy(TEST_POLICY_NOT_D13, true, 2, null, null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsAOneAttemptThreshold() {
    assertThatThrownBy(() -> configured(1, 3, 2, 3)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void rejectsDecreasingThresholdsAndZeroItems() {
    assertThatThrownBy(() -> configured(3, 2, 2, 3)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> configured(2, 3, 3, 2)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> configured(2, 3, 0, 2)).isInstanceOf(IllegalArgumentException.class);
  }

  private static MaturityPolicy configured(
      int emerging, int established, int emergingItems, int establishedItems) {
    return new MaturityPolicy(
        TEST_POLICY_NOT_D13,
        true,
        emerging,
        emergingItems,
        established,
        establishedItems,
        Duration.ofDays(7));
  }
}
