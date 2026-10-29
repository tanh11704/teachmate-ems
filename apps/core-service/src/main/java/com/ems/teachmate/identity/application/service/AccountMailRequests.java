package com.ems.teachmate.identity.application.service;

import java.time.Instant;

public final class AccountMailRequests {
  private AccountMailRequests() {}

  public record VerificationMailRequested(String email, String rawToken, Instant expiresAt) {
    @Override
    public String toString() {
      return "VerificationMailRequested[content=<redacted>]";
    }
  }

  public record RegistrationNoticeRequested(String email) {
    @Override
    public String toString() {
      return "RegistrationNoticeRequested[content=<redacted>]";
    }
  }
}
