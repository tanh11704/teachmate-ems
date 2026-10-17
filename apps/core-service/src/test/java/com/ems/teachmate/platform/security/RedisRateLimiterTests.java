package com.ems.teachmate.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.platform.security.RateLimiter.Decision;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class RedisRateLimiterTests {
  @Container
  static final GenericContainer<?> REDIS =
      new GenericContainer<>(DockerImageName.parse("redis:7.4.5-alpine")).withExposedPorts(6379);

  private static LettuceConnectionFactory connectionFactory;
  private static RedisRateLimiter first;
  private static RedisRateLimiter second;

  @BeforeAll
  static void connect() {
    connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
    connectionFactory.afterPropertiesSet();
    StringRedisTemplate template = new StringRedisTemplate(connectionFactory);
    template.afterPropertiesSet();
    first = new RedisRateLimiter(template);
    second = new RedisRateLimiter(template);
  }

  @AfterAll
  static void disconnect() {
    connectionFactory.destroy();
  }

  @Test
  void sharesAtomicLimitAcrossApplicationInstances() {
    String key = "auth:" + UUID.randomUUID();

    assertThat(first.acquire(key, 2, Duration.ofMinutes(1)).allowed()).isTrue();
    assertThat(second.acquire(key, 2, Duration.ofMinutes(1)).allowed()).isTrue();
    Decision rejected = first.acquire(key, 2, Duration.ofMinutes(1));

    assertThat(rejected.allowed()).isFalse();
    assertThat(rejected.retryAfterSeconds()).isBetween(1L, 60L);
  }
}
