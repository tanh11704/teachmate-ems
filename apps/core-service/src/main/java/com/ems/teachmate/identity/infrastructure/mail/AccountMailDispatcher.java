package com.ems.teachmate.identity.infrastructure.mail;

import com.ems.teachmate.identity.application.port.out.AccountMailer;
import com.ems.teachmate.identity.application.service.AccountMailRequests.RegistrationNoticeRequested;
import com.ems.teachmate.identity.application.service.AccountMailRequests.VerificationMailRequested;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@Slf4j
public class AccountMailDispatcher {
  private final AccountMailer mailer;
  private final Executor executor;
  private final String verifyBaseUrl;
  private final String loginUrl;

  public AccountMailDispatcher(
      AccountMailer mailer,
      @Qualifier("accountMailExecutor") Executor executor,
      @Value("${teachmate.auth.email-verification.base-url}") String verifyBaseUrl,
      @Value("${teachmate.auth.login-url}") String loginUrl) {
    this.mailer = mailer;
    this.executor = executor;
    this.verifyBaseUrl = verifyBaseUrl;
    this.loginUrl = loginUrl;
  }

  // Do not use @TransactionalEventListener here: Spring Modulith persists those payloads,
  // including the raw token. This synchronous listener only registers an in-memory callback.
  @EventListener
  public void verification(VerificationMailRequested event) {
    afterCommit(
        () -> {
          try {
            mailer.sendVerification(
                event.email(),
                verifyBaseUrl
                    + "?token="
                    + URLEncoder.encode(event.rawToken(), StandardCharsets.UTF_8),
                event.expiresAt());
          } catch (Exception exception) {
            log.warn("Không thể gửi email xác minh; người dùng có thể yêu cầu gửi lại.");
          }
        });
  }

  @EventListener
  public void notice(RegistrationNoticeRequested event) {
    afterCommit(
        () -> {
          try {
            mailer.sendRegistrationNotice(event.email(), loginUrl);
          } catch (Exception exception) {
            log.warn("Không thể gửi thông báo đăng ký tài khoản.");
          }
        });
  }

  private void afterCommit(Runnable mail) {
    if (!TransactionSynchronizationManager.isActualTransactionActive()) return;
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            executor.execute(mail);
          }
        });
  }
}
