package com.ems.teachmate.identity;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier.VerifiedIdentity;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class GoogleAccountTakeoverTests extends AuthHttpTestSupport {
  @MockitoBean ExternalIdentityVerifier identities;

  HttpResponse<String> google(String email, String subject, String intent) throws Exception {
    String credential = "test-google-" + UUID.randomUUID();
    when(identities.verifyGoogle(credential))
        .thenReturn(new VerifiedIdentity(subject, email, true));
    return post("google", Map.of("credential", credential, "intent", intent));
  }

  @Test
  void googleTakesOverPendingAccountAndDiscardsAttackerPasswordAndIntent() throws Exception {
    String email = email();
    register(email, PASSWORD);
    String token = mail.awaitVerificationToken(email);
    String subject = "test-subject-" + UUID.randomUUID();
    HttpResponse<String> response = google(email, subject, "LEARNING");
    assertMatches("loginWithGoogle", 200, response);
    assertThat(
            data(response).path("user").path("memberships").get(0).path("roles").get(0).asString())
        .isEqualTo("STUDENT");
    assertThat(
            jdbc.queryForObject(
                "SELECT password_hash FROM identity.accounts WHERE email=?", String.class, email))
        .isNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT google_subject FROM identity.accounts WHERE email=?", String.class, email))
        .isEqualTo(subject);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM identity.accounts WHERE email=?", String.class, email))
        .isEqualTo("ACTIVE");
    assertThat(confirm(token, PASSWORD).statusCode()).isEqualTo(422);
    assertThat(login(email, PASSWORD).statusCode()).isEqualTo(401);
    assertThat(memberships(email)).isEqualTo(1);
  }

  @Test
  void legacyAccountMustVerifyBeforeGoogleLinkingAndRetainsItsPassword() throws Exception {
    String email = email();
    HttpResponse<String> old = verified(email);
    jdbc.update("UPDATE identity.accounts SET email_verified_at=NULL WHERE email=?", email);
    String subject = "legacy-subject-" + UUID.randomUUID();
    HttpResponse<String> blocked = google(email, subject, "LEARNING");
    assertMatches("loginWithGoogle", 422, blocked);
    assertThat(json.readTree(blocked.body()).path("code").asString())
        .isEqualTo("EMAIL_VERIFICATION_REQUIRED");
    assertThat(
            jdbc.queryForObject(
                "SELECT google_subject FROM identity.accounts WHERE email=?", String.class, email))
        .isNull();
    releaseCooldown(email);
    assertThat(resend(email).statusCode()).isEqualTo(202);
    String token = mail.awaitVerificationToken(email);
    assertThat(confirm(token, "wrong-test-password").statusCode()).isEqualTo(422);
    assertThat(confirm(token, PASSWORD).statusCode()).isEqualTo(200);
    assertThat(refresh(cookie(old)).statusCode()).isEqualTo(401);
    assertThat(me(data(old).path("accessToken").asString()).statusCode()).isEqualTo(401);
    assertThat(google(email, subject, "LEARNING").statusCode()).isEqualTo(200);
    assertThat(login(email, PASSWORD).statusCode()).isEqualTo(200);
    assertThat(memberships(email)).isEqualTo(1);
  }

  @Test
  void verifiedAccountRetainsPasswordAndUnverifiedGoogleEmailIsRejected() throws Exception {
    String email = email();
    verified(email);
    assertThat(google(email, "verified-subject-" + UUID.randomUUID(), "TEACHING").statusCode())
        .isEqualTo(200);
    assertThat(login(email, PASSWORD).statusCode()).isEqualTo(200);
    when(identities.verifyGoogle("test-unverified-google"))
        .thenReturn(new VerifiedIdentity("test-unverified-subject", email(), false));
    HttpResponse<String> rejected =
        post("google", Map.of("credential", "test-unverified-google", "intent", "TEACHING"));
    assertThat(rejected.statusCode()).isEqualTo(401);
    assertThat(json.readTree(rejected.body()).path("code").asString())
        .isEqualTo("INVALID_GOOGLE_IDENTITY");
  }

  @Test
  void simultaneousGoogleAndConfirmationNeverProvisionTwice() throws Exception {
    String email = email();
    register(email, PASSWORD);
    String token = mail.awaitVerificationToken(email);
    String credential = "test-racing-google-" + UUID.randomUUID();
    when(identities.verifyGoogle(credential))
        .thenReturn(new VerifiedIdentity("racing-subject-" + UUID.randomUUID(), email, true));
    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<HttpResponse<String>> confirmation = executor.submit(() -> confirm(token, PASSWORD));
      Future<HttpResponse<String>> google =
          executor.submit(
              () -> post("google", Map.of("credential", credential, "intent", "LEARNING")));
      assertThat(google.get().statusCode()).isEqualTo(200);
      assertThat(confirmation.get().statusCode()).isIn(200, 422);
    }
    assertThat(memberships(email)).isEqualTo(1);
    assertThat(confirm(token, PASSWORD).statusCode()).isEqualTo(422);
  }

  @Test
  void suspendedAndDisabledAccountsCannotBeLinked() throws Exception {
    for (String status : new String[] {"SUSPENDED", "DISABLED"}) {
      String email = email();
      verified(email);
      jdbc.update("UPDATE identity.accounts SET status=? WHERE email=?", status, email);
      assertThat(google(email, "blocked-subject-" + UUID.randomUUID(), "TEACHING").statusCode())
          .isEqualTo(401);
    }
  }
}
