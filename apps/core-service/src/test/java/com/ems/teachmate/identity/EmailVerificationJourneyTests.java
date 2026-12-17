package com.ems.teachmate.identity;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.service.EmailVerificationService;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class EmailVerificationJourneyTests extends AuthHttpTestSupport {
  @org.springframework.beans.factory.annotation.Autowired
  EmailVerificationService verificationService;

  @org.springframework.beans.factory.annotation.Autowired
  org.springframework.transaction.support.TransactionTemplate transactions;

  @Test
  void rolledBackRegistrationNeverSendsMail() throws Exception {
    String email = email();
    transactions.executeWithoutResult(
        status -> {
          verificationService.register(
              new RegisterAccountCommand(email, PASSWORD, OnboardingIntent.TEACHING));
          status.setRollbackOnly();
        });
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.accounts WHERE email=?", Integer.class, email))
        .isZero();
    mail.assertNoMail(email, Duration.ofMillis(200));
  }

  @Test
  void pendingRegistrationHasNoPasswordSessionOrWorkspaceUntilVerified() throws Exception {
    String email = email();
    HttpResponse<String> accepted = register(email.toUpperCase(), PASSWORD);
    assertMatches("register", 202, accepted);
    assertThat(data(accepted).path("nextStep").asString()).isEqualTo("VERIFY_EMAIL");
    assertThat(accepted.body()).doesNotContain("accessToken", PASSWORD, "passwordHash");
    assertThat(accepted.headers().firstValue("Set-Cookie")).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM identity.accounts WHERE email=?", String.class, email))
        .isEqualTo("PENDING_VERIFICATION");
    assertThat(
            jdbc.queryForObject(
                "SELECT password_hash FROM identity.accounts WHERE email=?", String.class, email))
        .isNull();
    assertThat(memberships(email)).isZero();
    assertThat(login(email, PASSWORD).statusCode()).isEqualTo(401);
    String token = mail.awaitVerificationToken(email);
    assertThat(
            jdbc.queryForObject(
                "SELECT token_hash FROM identity.email_verifications WHERE account_id=?",
                String.class,
                id(email)))
        .isNotEqualTo(token)
        .hasSize(64);
    assertThat(
            jdbc.queryForObject(
                "SELECT extract(epoch FROM (expires_at-created_at))::bigint FROM identity.email_verifications WHERE account_id=?",
                Long.class,
                id(email)))
        .isEqualTo(86400L);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.event_publication WHERE serialized_event LIKE ?",
                Integer.class,
                "%" + token + "%"))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.event_publication_archive WHERE serialized_event LIKE ?",
                Integer.class,
                "%" + token + "%"))
        .isZero();
    HttpResponse<String> confirmed = confirm(token, PASSWORD);
    assertMatches("confirmEmailVerification", 200, confirmed);
    assertThat(confirmed.headers().firstValue("Set-Cookie")).isPresent();
    assertThat(
            data(confirmed).path("user").path("memberships").get(0).path("permissions").toString())
        .contains("CLASSROOM_MANAGE");
    assertThat(
            jdbc.queryForObject(
                "SELECT email_verified_at IS NOT NULL AND status='ACTIVE' FROM identity.accounts WHERE email=?",
                Boolean.class,
                email))
        .isTrue();
    assertThat(memberships(email)).isEqualTo(1);
    assertThat(login(email, PASSWORD).statusCode()).isEqualTo(200);
    assertInvalid(confirm(token, PASSWORD));
  }

  @Test
  void duplicateActiveRegistrationHasUniformResponseAndOnlyNoticeMail() throws Exception {
    String active = email();
    verified(active);
    HttpResponse<String> duplicate = register(active, PASSWORD);
    String fresh = email();
    HttpResponse<String> accepted = register(fresh, PASSWORD);
    assertThat(duplicate.statusCode()).isEqualTo(accepted.statusCode()).isEqualTo(202);
    assertThat(duplicate.headers().firstValue("Set-Cookie")).isEmpty();
    for (String field : new String[] {"data", "code", "success"})
      assertThat(json.readTree(duplicate.body()).path(field))
          .isEqualTo(json.readTree(accepted.body()).path(field));
    mail.awaitNotice(active);
    mail.assertNoMail(active, Duration.ofMillis(150));
    mail.awaitVerificationToken(fresh);
  }

  @Test
  void eachAttemptRequiresItsOwnPasswordAndActivationConsumesEveryLink() throws Exception {
    String email = email();
    register(email, PASSWORD);
    String first = mail.awaitVerificationToken(email);
    releaseCooldown(email);
    String other = "different-test-password-456";
    register(email, other);
    String second = mail.awaitVerificationToken(email);
    assertInvalid(confirm(second, PASSWORD));
    assertThat(confirm(first, PASSWORD).statusCode()).isEqualTo(200);
    assertInvalid(confirm(second, other));
    assertThat(login(email, other).statusCode()).isEqualTo(401);
  }

  @Test
  void expiredUnknownAndMalformedRequestsAreRejected() throws Exception {
    String email = email();
    register(email, PASSWORD);
    String token = mail.awaitVerificationToken(email);
    jdbc.update(
        "UPDATE identity.email_verifications SET expires_at=now()-interval '1 minute' WHERE account_id=?",
        id(email));
    assertInvalid(confirm(token, PASSWORD));
    assertInvalid(confirm("unknown-test-token", PASSWORD));
    assertThat(confirm("", PASSWORD).statusCode()).isEqualTo(422);
    assertThat(resend("invalid").statusCode()).isEqualTo(422);
    assertThat(json.readTree(resend("invalid").body()).path("code").asString())
        .isEqualTo("VALIDATION_ERROR");
  }

  @Test
  void resendIsSilentAndBoundedByCooldownAndDailyCap() throws Exception {
    String email = email();
    register(email, PASSWORD);
    mail.awaitVerificationToken(email);
    assertThat(resend(email).statusCode()).isEqualTo(202);
    mail.assertNoMail(email, Duration.ofMillis(150));
    for (int i = 1; i < 5; i++) {
      releaseCooldown(email);
      assertThat(resend(email).statusCode()).isEqualTo(202);
      mail.awaitVerificationToken(email);
    }
    releaseCooldown(email);
    assertThat(resend(email).statusCode()).isEqualTo(202);
    mail.assertNoMail(email, Duration.ofMillis(150));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.account_mail_dispatches WHERE account_id=?",
                Integer.class,
                id(email)))
        .isEqualTo(5);
    jdbc.update(
        "UPDATE identity.account_mail_dispatches SET created_at=now()-interval '25 hours' WHERE account_id=?",
        id(email));
    assertThat(resend(email).statusCode()).isEqualTo(202);
    mail.awaitVerificationToken(email);
    String active = email();
    verified(active);
    for (String target : new String[] {email(), active}) {
      HttpResponse<String> response = resend(target);
      assertMatches("resendEmailVerification", 202, response);
      assertThat(data(response).path("nextStep").asString()).isEqualTo("VERIFY_EMAIL");
      assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
      mail.assertNoMail(target, Duration.ofMillis(100));
    }
  }

  @Test
  void concurrentRegistrationsAndConfirmationsCreateOneAccountAndOneWorkspace() throws Exception {
    String email = email();
    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<HttpResponse<String>> attempt = () -> register(email, PASSWORD);
      Future<HttpResponse<String>> first = executor.submit(attempt);
      Future<HttpResponse<String>> second = executor.submit(attempt);
      assertThat(first.get().statusCode()).isEqualTo(202);
      assertThat(second.get().statusCode()).isEqualTo(202);
      String token = mail.awaitVerificationToken(email);
      mail.assertNoMail(email, Duration.ofMillis(150));
      Callable<HttpResponse<String>> confirmation = () -> confirm(token, PASSWORD);
      Future<HttpResponse<String>> a = executor.submit(confirmation);
      Future<HttpResponse<String>> b = executor.submit(confirmation);
      assertThat(new int[] {a.get().statusCode(), b.get().statusCode()})
          .containsExactlyInAnyOrder(200, 422);
    }
    assertThat(memberships(email)).isEqualTo(1);
  }

  private void assertInvalid(HttpResponse<String> response) {
    assertThat(response.statusCode()).isEqualTo(422);
    assertThat(json.readTree(response.body()).path("code").asString())
        .isEqualTo("INVALID_EMAIL_VERIFICATION");
  }
}
