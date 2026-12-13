package com.ems.teachmate.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import tools.jackson.databind.ObjectMapper;

class RateLimitFilterTests {
  private final RateLimitFilter filter =
      new RateLimitFilter(
          new InMemoryRateLimiter(),
          new ObjectMapper(),
          "/api/v1",
          1,
          1,
          2,
          3,
          Duration.ofMinutes(1));

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void authenticatedAccountsBehindOneNatHaveIndependentBuckets() throws Exception {
    authenticate("student-a");
    assertThat(request("/api/v1/auth/me", "203.0.113.1", "198.51.100.1")).isEqualTo(200);
    authenticate("student-b");
    assertThat(request("/api/v1/classrooms/join", "203.0.113.1", "198.51.100.1")).isEqualTo(200);
    authenticate("student-a");
    assertThat(request("/api/v1/classrooms/join", "203.0.113.2", "198.51.100.2")).isEqualTo(429);
  }

  @Test
  void anonymousAuthBucketsIgnoreForgedForwardedHeaders() throws Exception {
    assertThat(request("/api/v1/auth/login", "203.0.113.1", "198.51.100.1")).isEqualTo(200);
    assertThat(request("/api/v1/auth/login", "203.0.113.1", "198.51.100.2")).isEqualTo(429);
  }

  @Test
  void sessionUpkeepUsesItsOwnBucketAndNeverConsumesCredentialAttempts() throws Exception {
    assertThat(request("/api/v1/auth/refresh", "203.0.113.9", "x")).isEqualTo(200);
    assertThat(request("/api/v1/auth/token", "203.0.113.9", "x")).isEqualTo(200);
    assertThat(request("/api/v1/auth/logout", "203.0.113.9", "x")).isEqualTo(429);
    // The class's portal refreshes did not spend the strict login/register budget.
    assertThat(request("/api/v1/auth/login", "203.0.113.9", "x")).isEqualTo(200);
    assertThat(request("/api/v1/auth/register", "203.0.113.9", "x")).isEqualTo(429);
  }

  @Test
  void verificationEndpointsShareTheCredentialBucket() throws Exception {
    assertThat(request("/api/v1/auth/email-verifications/resend", "203.0.113.20", "x"))
        .isEqualTo(200);
    assertThat(request("/api/v1/auth/email-verifications/confirm", "203.0.113.20", "x"))
        .isEqualTo(429);
    assertThat(request("/api/v1/auth/login", "203.0.113.20", "x")).isEqualTo(429);
    assertThat(request("/api/v1/auth/email-verifications/confirm", "203.0.113.21", "x"))
        .isEqualTo(200);
    assertThat(request("/api/v1/auth/register", "203.0.113.21", "x")).isEqualTo(429);
  }

  @Test
  void telemetryUsesAnIndependentAccountQuota() throws Exception {
    java.util.List<String> keys = new java.util.ArrayList<>();
    RateLimiter limiter =
        (key, capacity, window) -> {
          keys.add(key + ":" + capacity);
          return new RateLimiter.Decision(true, 0);
        };
    RateLimitFilter traced =
        new RateLimitFilter(
            limiter, new ObjectMapper(), "/api/v1", 1, 1, 2, 3, Duration.ofMinutes(1));
    authenticate("student-c");
    traced.doFilter(
        new MockHttpServletRequest("POST", "/api/v1/telemetry/batch"),
        new MockHttpServletResponse(),
        (req, res) -> {});
    traced.doFilter(
        new MockHttpServletRequest("PUT", "/api/v1/attempts/some-id/answers/question"),
        new MockHttpServletResponse(),
        (req, res) -> {});
    assertThat(keys).containsExactly("telemetry:account:student-c:3", "api:account:student-c:1");

    for (int request = 0; request < 3; request++) {
      assertThat(request("/api/v1/telemetry/batch", "203.0.113.1", "x")).isEqualTo(200);
    }
    assertThat(request("/api/v1/telemetry/%62atch", "203.0.113.1", "x")).isEqualTo(429);
    assertThat(request("/api/v1/auth/me", "203.0.113.1", "x")).isEqualTo(200);
  }

  private void authenticate(String subject) {
    Jwt token = Jwt.withTokenValue("test-token").header("alg", "HS256").subject(subject).build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
  }

  private int request(String path, String ip, String forwarded) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
    request.setRemoteAddr(ip);
    request.addHeader("X-Forwarded-For", forwarded);
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, (req, res) -> {});
    return response.getStatus();
  }
}
