package com.ems.teachmate.identity.application.port.out;

import java.time.Instant;

public interface AccountMailer {
  void sendVerification(String recipient, String verifyUrl, Instant expiresAt);

  void sendRegistrationNotice(String recipient, String loginUrl);
}
