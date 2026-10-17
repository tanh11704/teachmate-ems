package com.ems.teachmate.platform.security;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    prefix = "teachmate.api-protection.rate-limit",
    name = "provider",
    havingValue = "memory")
public class InMemoryRateLimiter implements RateLimiter {
  private static final int MAX_BUCKETS = 50_000;
  private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
  private final AtomicLong operations = new AtomicLong();
  private final Clock clock;

  public InMemoryRateLimiter() {
    this(Clock.systemUTC());
  }

  InMemoryRateLimiter(Clock clock) {
    this.clock = clock;
  }

  @Override
  public Decision acquire(String key, int capacity, Duration window) {
    long now = clock.millis();
    long duration = window.toMillis();
    Window current =
        windows.compute(
            key,
            (ignored, previous) ->
                previous == null || now >= previous.resetAt
                    ? new Window(1, now + duration)
                    : new Window(previous.count + 1, previous.resetAt));
    if (operations.incrementAndGet() % 1_000 == 0) {
      windows.entrySet().removeIf(entry -> now >= entry.getValue().resetAt);
    }
    if (windows.size() > MAX_BUCKETS) windows.clear();
    return new Decision(
        current.count <= capacity, Math.max(1, (current.resetAt - now + 999) / 1_000));
  }

  private record Window(int count, long resetAt) {}
}
