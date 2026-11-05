package com.ems.teachmate.platform.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    prefix = "teachmate.api-protection.rate-limit",
    name = "provider",
    havingValue = "redis",
    matchIfMissing = true)
public class RedisRateLimiter implements RateLimiter {
  private static final RedisScript<List> ACQUIRE =
      RedisScript.of(
          """
          local count = redis.call('INCR', KEYS[1])
          if count == 1 then
            redis.call('PEXPIRE', KEYS[1], ARGV[1])
          end
          return {count, redis.call('PTTL', KEYS[1])}
          """,
          List.class);

  private final StringRedisTemplate redis;

  public RedisRateLimiter(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public Decision acquire(String key, int capacity, Duration window) {
    try {
      List<?> result =
          redis.execute(
              ACQUIRE,
              List.of("teachmate:rate-limit:" + digest(key)),
              Long.toString(window.toMillis()));
      if (result == null || result.size() != 2) return new Decision(false, 5);
      long count = ((Number) result.get(0)).longValue();
      long ttlMillis = ((Number) result.get(1)).longValue();
      return new Decision(count <= capacity, Math.max(1, (ttlMillis + 999) / 1_000));
    } catch (DataAccessException exception) {
      return new Decision(false, 5);
    }
  }

  private static String digest(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("JVM không hỗ trợ SHA-256", exception);
    }
  }
}
