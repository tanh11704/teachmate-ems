package com.ems.teachmate.identity.infrastructure.security.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class RefreshTokenCookieFactoryTests {
  private static final Instant NOW = Instant.parse("2026-10-17T08:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  @Test
  void issueAndClearUseTheSameSecureCookieScope() {
    RefreshTokenCookieFactory factory =
        new RefreshTokenCookieFactory("test_refresh", true, "Strict", "/api/v1", CLOCK);
    ResponseCookie issued = factory.issue("test-token", NOW.plusSeconds(3600));
    ResponseCookie cleared = factory.clear();

    for (ResponseCookie cookie : new ResponseCookie[] {issued, cleared}) {
      assertThat(cookie.isHttpOnly()).isTrue();
      assertThat(cookie.isSecure()).isTrue();
      assertThat(cookie.getSameSite()).isEqualTo("Strict");
      assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
      assertThat(cookie.getDomain()).isNull();
      assertThat(cookie.getName()).isEqualTo("test_refresh");
    }
    assertThat(issued.getMaxAge()).isEqualTo(Duration.ofHours(1));
    assertThat(cleared.getMaxAge()).isZero();
    assertThat(cleared.getValue()).isEmpty();
  }

  @Test
  void respectsLocalAndSameSiteConfiguration() {
    RefreshTokenCookieFactory factory =
        new RefreshTokenCookieFactory("local_refresh", false, "lax", "/custom/api", CLOCK);
    ResponseCookie cookie = factory.issue("test-token", NOW.plusSeconds(60));
    assertThat(cookie.isSecure()).isFalse();
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.getPath()).isEqualTo("/custom/api/auth");
  }

  @Test
  void rejectsSameSiteNoneAndUnknownValues() {
    for (String sameSite : new String[] {"None", "invalid"}) {
      assertThatThrownBy(
              () -> new RefreshTokenCookieFactory("test_refresh", true, sameSite, "/api/v1", CLOCK))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("AUTH_REFRESH_COOKIE_SAME_SITE");
    }
  }
}
