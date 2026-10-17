package com.ems.teachmate.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.platform.security.RateLimiter.Decision;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class InMemoryRateLimiterTests {
  @Test
  void rejectsRequestsOverCapacityWithoutLeakingCallerData() {
    InMemoryRateLimiter limiter =
        new InMemoryRateLimiter(Clock.fixed(Instant.parse("2026-09-23T00:00:00Z"), ZoneOffset.UTC));

    assertThat(limiter.acquire("auth:127.0.0.1", 2, Duration.ofMinutes(1)).allowed()).isTrue();
    assertThat(limiter.acquire("auth:127.0.0.1", 2, Duration.ofMinutes(1)).allowed()).isTrue();
    Decision rejected = limiter.acquire("auth:127.0.0.1", 2, Duration.ofMinutes(1));

    assertThat(rejected.allowed()).isFalse();
    assertThat(rejected.retryAfterSeconds()).isEqualTo(60);
  }
}
