package com.ems.teachmate.identity.application.query;

import java.time.Instant;

public record IssuedAuthSession(
    AuthSession session, String refreshToken, Instant refreshTokenExpiresAt) {
  @Override
  public String toString() {
    return "IssuedAuthSession[session=" + session + ", refreshToken=<redacted>]";
  }
}
