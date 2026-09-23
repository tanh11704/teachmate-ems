package com.ems.teachmate.platform.security;

import java.time.Duration;

public interface RateLimiter {
  Decision acquire(String key, int capacity, Duration window);

  record Decision(boolean allowed, long retryAfterSeconds) {}
}
