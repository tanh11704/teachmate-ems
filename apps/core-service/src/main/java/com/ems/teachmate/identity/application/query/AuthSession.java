package com.ems.teachmate.identity.application.query;

import java.time.Instant;

public record AuthSession(String accessToken, Instant expiresAt, AccountView user) {
  @Override
  public String toString() {
    return "AuthSession[accessToken=<redacted>, expiresAt=" + expiresAt + ", user=" + user + "]";
  }
}
