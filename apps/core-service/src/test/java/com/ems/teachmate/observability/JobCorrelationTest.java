package com.ems.teachmate.observability;

import static com.ems.teachmate.observability.CorrelationIdFilter.ATTRIBUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class JobCorrelationTest {
  @Test
  void setsJobIdAndClearsItAfterSuccess() {
    JobCorrelation.run(
        "subscription-expiry",
        () -> assertThat(MDC.get(ATTRIBUTE)).matches("job-subscription-expiry-[0-9a-f-]{36}"));
    assertThat(MDC.get(ATTRIBUTE)).isNull();
  }

  @Test
  void restoresPreviousIdAndPropagatesFailure() {
    RuntimeException failure = new RuntimeException("job failed");
    Runnable job =
        () -> {
          throw failure;
        };
    try (MDC.MDCCloseable ignored = MDC.putCloseable(ATTRIBUTE, "caller")) {
      assertThatThrownBy(() -> JobCorrelation.run("active-student-cycle-close", job))
          .isSameAs(failure);
      assertThat(MDC.get(ATTRIBUTE)).isEqualTo("caller");
    }
  }
}
