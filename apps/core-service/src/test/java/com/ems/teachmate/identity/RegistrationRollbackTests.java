package com.ems.teachmate.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier.VerifiedIdentity;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

class RegistrationRollbackTests extends AuthHttpTestSupport {
  @MockitoSpyBean WorkspaceStore workspaces;
  @MockitoSpyBean MembershipStore membershipStore;
  @MockitoSpyBean RefreshTokenStore refreshTokens;
  @MockitoBean ExternalIdentityVerifier identities;

  private enum EntryPoint {
    EMAIL_CONFIRM,
    GOOGLE_NEW,
    GOOGLE_TAKEOVER
  }

  private enum FaultPoint {
    AFTER_ACCOUNT,
    AFTER_WORKSPACE,
    AFTER_MEMBERSHIP
  }

  static Stream<Arguments> registrationFaults() {
    return Arrays.stream(EntryPoint.values())
        .flatMap(
            entry -> Arrays.stream(FaultPoint.values()).map(fault -> Arguments.of(entry, fault)));
  }

  @ParameterizedTest
  @MethodSource("registrationFaults")
  void failedRegistrationRollsBackEveryWrittenRow(EntryPoint entry, FaultPoint fault)
      throws Exception {
    String email = email();
    Map<String, String> request = prepareRequest(entry, email);
    AtomicReference<UUID> accountId = new AtomicReference<>();
    AtomicReference<UUID> workspaceId = new AtomicReference<>();
    AtomicBoolean injected = injectFault(email, fault, accountId, workspaceId);

    HttpResponse<String> response = send(entry, request);

    assertThat(injected.get()).as("requested fault reached after JDBC assertions").isTrue();
    assertRolledBack(entry, email, response, accountId.get(), workspaceId.get());
  }

  @ParameterizedTest
  @EnumSource(EntryPoint.class)
  void sameRequestSucceedsAfterProvisioningFailureWithoutDuplicateWorkspace(EntryPoint entry)
      throws Exception {
    String email = email();
    Map<String, String> request = prepareRequest(entry, email);
    AtomicReference<UUID> accountId = new AtomicReference<>();
    AtomicReference<UUID> workspaceId = new AtomicReference<>();
    AtomicBoolean injected = injectFault(email, FaultPoint.AFTER_WORKSPACE, accountId, workspaceId);
    HttpResponse<String> failed = send(entry, request);
    assertThat(injected.get()).as("requested fault reached after JDBC assertions").isTrue();
    assertRolledBack(entry, email, failed, accountId.get(), workspaceId.get());

    reset(workspaces, membershipStore, refreshTokens);
    HttpResponse<String> retried = send(entry, request);

    assertThat(retried.statusCode()).isEqualTo(200);
    assertThat(memberships(email)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.workspaces w"
                    + " JOIN identity.memberships m ON m.workspace_id=w.id WHERE m.account_id=?",
                Integer.class,
                id(email)))
        .isEqualTo(1);
    if (entry != EntryPoint.GOOGLE_NEW) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM identity.email_verifications"
                      + " WHERE account_id=? AND consumed_at IS NULL",
                  Integer.class,
                  id(email)))
          .isZero();
    }
  }

  private Map<String, String> prepareRequest(EntryPoint entry, String email) throws Exception {
    String token = null;
    if (entry != EntryPoint.GOOGLE_NEW) {
      assertThat(register(email, PASSWORD).statusCode()).isEqualTo(202);
      token = mail.awaitVerificationToken(email);
    }
    if (entry == EntryPoint.EMAIL_CONFIRM) {
      return Map.of("token", token, "password", PASSWORD);
    }
    String credential = "test-google-" + UUID.randomUUID();
    when(identities.verifyGoogle(credential))
        .thenReturn(new VerifiedIdentity("test-subject-" + UUID.randomUUID(), email, true));
    return Map.of("credential", credential, "intent", "TEACHING");
  }

  private HttpResponse<String> send(EntryPoint entry, Map<String, String> request)
      throws Exception {
    return entry == EntryPoint.EMAIL_CONFIRM
        ? post("email-verifications/confirm", request)
        : google(request.get("credential"), request.get("intent"));
  }

  private HttpResponse<String> google(String credential, String intent) throws Exception {
    return post("google", Map.of("credential", credential, "intent", intent));
  }

  private AtomicBoolean injectFault(
      String email,
      FaultPoint fault,
      AtomicReference<UUID> accountId,
      AtomicReference<UUID> workspaceId) {
    AtomicBoolean injected = new AtomicBoolean();
    doAnswer(
            call -> {
              accountId.set(id(email));
              WorkspaceProfile workspace = call.getArgument(0);
              workspaceId.set(workspace.id());
              assertThat(
                      jdbc.queryForObject(
                          "SELECT status FROM identity.accounts WHERE id=?",
                          String.class,
                          accountId.get()))
                  .as("account activated before workspace provisioning")
                  .isEqualTo("ACTIVE");
              if (fault == FaultPoint.AFTER_ACCOUNT) {
                injected.set(true);
                throw new DataAccessResourceFailureException("Simulated registration fault");
              }
              return call.callRealMethod();
            })
        .when(workspaces)
        .create(any());
    if (fault == FaultPoint.AFTER_WORKSPACE) {
      doAnswer(
              call -> {
                assertWorkspaceWritten(workspaceId.get());
                injected.set(true);
                throw new DataAccessResourceFailureException("Simulated registration fault");
              })
          .when(membershipStore)
          .create(any());
    }
    if (fault == FaultPoint.AFTER_MEMBERSHIP) {
      doAnswer(
              call -> {
                assertWorkspaceWritten(workspaceId.get());
                assertThat(
                        jdbc.queryForObject(
                            "SELECT count(*) FROM identity.memberships"
                                + " WHERE account_id=? AND workspace_id=?",
                            Integer.class,
                            accountId.get(),
                            workspaceId.get()))
                    .isEqualTo(1);
                injected.set(true);
                throw new DataAccessResourceFailureException("Simulated registration fault");
              })
          .when(refreshTokens)
          .save(any());
    }
    return injected;
  }

  private void assertWorkspaceWritten(UUID workspaceId) {
    assertThat(workspaceId).isNotNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.workspaces WHERE id=?",
                Integer.class,
                workspaceId))
        .isEqualTo(1);
  }

  private void assertRolledBack(
      EntryPoint entry,
      String email,
      HttpResponse<String> response,
      UUID accountId,
      UUID workspaceId) {
    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo("INTERNAL_ERROR");
    assertThat(response.headers().allValues("Set-Cookie")).isEmpty();
    assertThat(response.body()).doesNotContain("Simulated");
    assertThat(accountId).as("account written before injected fault").isNotNull();
    if (entry == EntryPoint.GOOGLE_NEW) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM identity.accounts WHERE email=?", Integer.class, email))
          .isZero();
    } else {
      Map<String, Object> account =
          jdbc.queryForMap(
              "SELECT status, email_verified_at, password_hash, google_subject"
                  + " FROM identity.accounts WHERE email=?",
              email);
      assertThat(account.get("status")).isEqualTo("PENDING_VERIFICATION");
      assertThat(account.get("email_verified_at")).isNull();
      assertThat(account.get("password_hash")).isNull();
      assertThat(account.get("google_subject")).isNull();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM identity.email_verifications"
                      + " WHERE account_id=? AND consumed_at IS NULL",
                  Integer.class,
                  accountId))
          .isGreaterThanOrEqualTo(1);
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.memberships WHERE account_id=?",
                Integer.class,
                accountId))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.refresh_tokens WHERE account_id=?",
                Integer.class,
                accountId))
        .isZero();
    assertThat(workspaceId).as("workspace ID assigned during provisioning").isNotNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.workspaces WHERE id=?",
                Integer.class,
                workspaceId))
        .isZero();
  }
}
