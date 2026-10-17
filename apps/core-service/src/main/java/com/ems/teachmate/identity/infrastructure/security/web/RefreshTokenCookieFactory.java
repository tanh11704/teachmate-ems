package com.ems.teachmate.identity.infrastructure.security.web;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class RefreshTokenCookieFactory {
  private final String name;
  private final boolean secure;
  private final String sameSite;
  private final String path;
  private final Clock clock;

  public RefreshTokenCookieFactory(
      @Value("${teachmate.auth.refresh-cookie.name:teachmate_refresh}") String name,
      @Value("${teachmate.auth.refresh-cookie.secure:true}") boolean secure,
      @Value("${teachmate.auth.refresh-cookie.same-site:Strict}") String sameSite,
      @Value("${teachmate.api.prefix}") String apiPrefix,
      Clock clock) {
    this.name = name;
    this.secure = secure;
    this.sameSite = sameSiteOf(sameSite);
    this.path = apiPrefix + "/auth";
    this.clock = clock;
  }

  public String name() {
    return name;
  }

  public String read(HttpServletRequest request) {
    if (request.getCookies() == null) return null;
    return Arrays.stream(request.getCookies())
        .filter(cookie -> cookie.getName().equals(name))
        .map(cookie -> cookie.getValue())
        .findFirst()
        .orElse(null);
  }

  public ResponseCookie issue(String token, Instant expiresAt) {
    Duration maxAge = Duration.between(clock.instant(), expiresAt);
    return base().value(token).maxAge(maxAge.isNegative() ? Duration.ZERO : maxAge).build();
  }

  public ResponseCookie clear() {
    return base().value("").maxAge(Duration.ZERO).build();
  }

  // SameSite=None cho phép trang khác site gửi POST /auth/refresh kèm cookie (CSRF làm xoay token
  // và kích hoạt reuse detection). Các portal phải cùng site với API nên chỉ chấp nhận Strict/Lax.
  private static String sameSiteOf(String configured) {
    return switch (configured.trim().toLowerCase(Locale.ROOT)) {
      case "strict" -> "Strict";
      case "lax" -> "Lax";
      default ->
          throw new IllegalStateException(
              "AUTH_REFRESH_COOKIE_SAME_SITE chỉ chấp nhận Strict hoặc Lax, nhận: " + configured);
    };
  }

  private ResponseCookie.ResponseCookieBuilder base() {
    return ResponseCookie.from(name, "")
        .httpOnly(true)
        .secure(secure)
        .sameSite(sameSite)
        .path(path);
  }
}
