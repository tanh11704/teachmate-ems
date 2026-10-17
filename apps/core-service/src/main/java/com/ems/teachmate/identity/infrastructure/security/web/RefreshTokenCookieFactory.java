package com.ems.teachmate.identity.infrastructure.security.web;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class RefreshTokenCookieFactory {
  private final String name;
  private final boolean secure;
  private final String sameSite;
  private final String path;

  public RefreshTokenCookieFactory(
      @Value("${teachmate.auth.refresh-cookie.name:teachmate_refresh}") String name,
      @Value("${teachmate.auth.refresh-cookie.secure:true}") boolean secure,
      @Value("${teachmate.auth.refresh-cookie.same-site:Strict}") String sameSite,
      @Value("${teachmate.api.prefix}") String apiPrefix) {
    this.name = name;
    this.secure = secure;
    this.sameSite = sameSite;
    this.path = apiPrefix + "/auth";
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
    Duration maxAge = Duration.between(Instant.now(), expiresAt);
    return base().value(token).maxAge(maxAge.isNegative() ? Duration.ZERO : maxAge).build();
  }

  public ResponseCookie clear() {
    return base().value("").maxAge(Duration.ZERO).build();
  }

  private ResponseCookie.ResponseCookieBuilder base() {
    return ResponseCookie.from(name, "")
        .httpOnly(true)
        .secure(secure)
        .sameSite(sameSite)
        .path(path);
  }
}
