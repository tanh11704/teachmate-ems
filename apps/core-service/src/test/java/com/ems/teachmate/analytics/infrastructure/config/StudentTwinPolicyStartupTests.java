package com.ems.teachmate.analytics.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.analytics.application.port.out.MaturityPolicySource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class StudentTwinPolicyStartupTests {
  private static final String PREFIX = "teachmate.student-twin.policy.";
  private static final String[] TEST_POLICY_NOT_D13 = {
    PREFIX + "version=test-only",
    PREFIX + "emerging-min-valid-items=2",
    PREFIX + "established-min-attempts=3",
    PREFIX + "established-min-valid-items=4",
    PREFIX + "max-evidence-age=P7D"
  };
  private final ApplicationContextRunner context =
      new ApplicationContextRunner().withUserConfiguration(ConfiguredMaturityPolicySource.class);

  @Test
  void startsWithNoThresholds() {
    context.run(
        ctx -> {
          assertThat(ctx).hasNotFailed();
          assertThat(ctx.getBean(MaturityPolicySource.class).current().configured()).isFalse();
          assertThat(ctx.getBean(MaturityPolicySource.class).current().version())
              .isEqualTo("d13-unconfigured");
        });
  }

  @Test
  void failsStartupWithOneThreshold() {
    context
        .withPropertyValues(PREFIX + "emerging-min-attempts=2")
        .run(ctx -> assertThat(ctx).hasFailed());
  }

  @Test
  void rejectsSingleAttemptThresholdButAcceptsAllValidValues() {
    context
        .withPropertyValues(TEST_POLICY_NOT_D13)
        .withPropertyValues(PREFIX + "emerging-min-attempts=1")
        .run(ctx -> assertThat(ctx).hasFailed());
    context
        .withPropertyValues(TEST_POLICY_NOT_D13)
        .withPropertyValues(PREFIX + "emerging-min-attempts=2")
        .run(
            ctx ->
                assertThat(ctx.getBean(MaturityPolicySource.class).current().configured())
                    .isTrue());
  }
}
