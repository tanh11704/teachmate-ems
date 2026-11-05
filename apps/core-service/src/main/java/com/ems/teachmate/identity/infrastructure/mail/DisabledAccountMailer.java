package com.ems.teachmate.identity.infrastructure.mail;

import com.ems.teachmate.identity.application.port.out.AccountMailer;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@ConditionalOnProperty(
    name = "teachmate.auth.mail.enabled",
    havingValue = "false",
    matchIfMissing = true)
class DisabledAccountMailer implements AccountMailer {
  private final AtomicBoolean warned = new AtomicBoolean();

  private void warnOnce() {
    if (warned.compareAndSet(false, true))
      log.warn("Email tài khoản đang tắt. Cần bật SMTP để hoàn tất xác minh email.");
  }

  public void sendVerification(String recipient, String verifyUrl, Instant expiresAt) {
    warnOnce();
  }

  public void sendRegistrationNotice(String recipient, String loginUrl) {
    warnOnce();
  }
}
