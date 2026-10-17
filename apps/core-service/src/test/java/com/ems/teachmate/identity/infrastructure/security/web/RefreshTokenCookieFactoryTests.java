package com.ems.teachmate.identity.infrastructure.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class RefreshTokenCookieFactoryTests {
  @Test
  void issueAndClearUseTheSameSecureCookieScope() {
    RefreshTokenCookieFactory factory =
        new RefreshTokenCookieFactory("test_refresh", true, "Strict", "/api/v1");
    ResponseCookie issued = factory.issue("test-token", Instant.now().plusSeconds(3600));
    ResponseCookie cleared = factory.clear();

    for (ResponseCookie cookie : new ResponseCookie[] {issued, cleared}) {
      assertThat(cookie.isHttpOnly()).isTrue();
      assertThat(cookie.isSecure()).isTrue();
      assertThat(cookie.getSameSite()).isEqualTo("Strict");
      assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
      assertThat(cookie.getDomain()).isNull();
      assertThat(cookie.getName()).isEqualTo("test_refresh");
    }
    assertThat(issued.getMaxAge()).isPositive();
    assertThat(cleared.getMaxAge()).isZero();
    assertThat(cleared.getValue()).isEmpty();
  }

  @Test
  void respectsLocalAndSameSiteConfiguration() {
    RefreshTokenCookieFactory factory =
        new RefreshTokenCookieFactory("local_refresh", false, "Lax", "/custom/api");
    ResponseCookie cookie = factory.issue("test-token", Instant.now().plusSeconds(60));
    assertThat(cookie.isSecure()).isFalse();
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.getPath()).isEqualTo("/custom/api/auth");
  }
}
