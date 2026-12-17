package com.ems.teachmate.consent;

import static com.ems.teachmate.consent.domain.model.ProcessingPurpose.*;
import static com.ems.teachmate.support.ConsentTestPolicy.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.consent.application.port.in.ProcessingEligibilityUseCase;
import com.ems.teachmate.consent.application.port.in.StudentDataDisclosureUseCase;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import com.ems.teachmate.guardian.application.port.out.GuardianInvitationMailer;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import({TestcontainersConfiguration.class, GuardianConsentIntegrationTests.MailConfig.class})
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GuardianConsentIntegrationTests {
  private static final String BASE = "/api/v1/consent";
  private static final String LINKS = "/api/v1/guardian-links";
  private static final String FLAGS = "/api/v1/feature-flags";
  private static final String PASSWORD = "Test!Aa1-guardian-consent";
  private final HttpClient http = HttpClient.newHttpClient();

  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired RecordingAccountMailer emailVerification;
  @Autowired Mailbox mailbox;
  @Autowired ProcessingEligibilityUseCase eligibility;
  @Autowired StudentDataDisclosureUseCase disclosure;

  @TestConfiguration
  static class MailConfig {
    @Bean
    @Primary
    Mailbox consentTestMailbox() {
      return new Mailbox();
    }
  }

  static class Mailbox implements GuardianInvitationMailer {
    final Map<String, String> codes = new ConcurrentHashMap<>();

    public boolean send(String email, String name, String url, String code, Instant expiry) {
      codes.put(email, code);
      return true;
    }
  }

  private record Account(UUID id, String email, String token, UUID tenant) {
    TenantContext context() {
      return new TenantContext(tenant, id, "consent-test");
    }
  }

  @BeforeEach
  void clearPolicyFixture() {
    jdbc.execute(
        """
        TRUNCATE consent.consent_events, consent.request_receipts, consent.guardian_consents,
          consent.student_age_declarations, consent.student_jurisdictions, consent.processing_policies
        """);
    jdbc.update(
        "DELETE FROM feature_flag.flag_rules WHERE flag_id IN (SELECT id FROM feature_flag.flags WHERE key=?)",
        FLAG);
  }

  @Test
  void policyAdminRechecksBothPermissionsAuditsAndRetiresVersions() throws Exception {
    Account admin = admin();
    for (String role : List.of("PARENTING", "TEACHING", "LEARNING")) {
      Account actor = register(role);
      problem(
          call(actor, "POST", BASE + "/policies", draft(1, Instant.now())), 403, "ACCESS_DENIED");
    }
    Account org = register("TEACHING");
    jdbc.update("UPDATE identity.memberships SET role='ORG_OWNER' WHERE account_id=?", org.id());
    problem(call(org, "POST", BASE + "/policies", draft(1, Instant.now())), 403, "ACCESS_DENIED");
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, 'CONSENT_POLICY_MANAGE', 'DENY')
        """,
        admin.id(),
        admin.tenant());
    problem(call(admin, "POST", BASE + "/policies", draft(1, Instant.now())), 403, "ACCESS_DENIED");
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id=? AND workspace_id=?",
        admin.id(),
        admin.tenant());
    enable(admin);
    assertThat(eligibility.isEnforcementActive()).isFalse();
    String first = create(admin, 1);
    JsonNode missing =
        problem(
            call(admin, "POST", BASE + "/policies/" + first + "/publish", Map.of()),
            422,
            "VALIDATION_ERROR");
    assertThat(missing.path("errors").get(0).path("field").asString())
        .isEqualTo("/approvalReference");
    String second = create(admin, 2);
    body(
        call(admin, "PUT", BASE + "/policies/" + second, draft(2, Instant.now().minusSeconds(60))),
        200);
    String discarded = create(admin, 3);
    body(call(admin, "DELETE", BASE + "/policies/" + discarded, null), 204);
    publish(admin, first);
    problem(
        call(admin, "PUT", BASE + "/policies/" + first, draft(1, Instant.now())),
        409,
        "CONSENT_STATE_CONFLICT");
    JsonNode published = publish(admin, second);
    assertThat(published.path("id").asString()).isEqualTo(second);
    assertThat(published.path("status").asString()).isEqualTo("PUBLISHED");
    assertThat(published.path("approvalReference").asString()).isEqualTo(APPROVAL);
    assertThat(published.path("createdBy").asString()).isEqualTo(admin.id().toString());
    assertThat(published.path("publishedBy").asString()).isEqualTo(admin.id().toString());
    assertThat(published.path("publishedAt").asString()).isNotBlank();
    assertThat(published.path("ageGroups").get(0).path("code").asString())
        .isEqualTo("NEEDS_GUARDIAN");
    assertThat(published.path("purposes").get(0).path("purpose").asString())
        .isEqualTo("CORE_ASSESSMENT");
    assertThat(eligibility.isEnforcementActive()).isTrue();
    assertThat(
            jdbc.queryForList(
                "SELECT status FROM consent.processing_policies ORDER BY version", String.class))
        .containsExactly("RETIRED", "PUBLISHED");
    assertThat(
            jdbc.queryForList(
                """
        SELECT action FROM platform.audit_trail WHERE target_id = ? AND target_type='PROCESSING_POLICY'
        """,
                String.class,
                first))
        .containsExactlyInAnyOrder("CONSENT_POLICY_CREATED", "CONSENT_POLICY_PUBLISHED");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT changes->'next'->>'approvalReference' FROM platform.audit_trail
        WHERE target_id=? AND action='CONSENT_POLICY_PUBLISHED'
        """,
                String.class,
                first))
        .isEqualTo(APPROVAL);
  }

  @Test
  void verifiedGuardianWithRealLinkGrantsExplicitPurposesAndWithdrawsUsingTheSameSessions()
      throws Exception {
    Account admin = admin(), student = register("LEARNING"), parent = register("PARENTING");
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("JURISDICTION_UNKNOWN");
    Instant verifiedAt = residency(student);
    assertThat(
            eligibility
                .evaluate(student.id(), CORE_ASSESSMENT, verifiedAt.minus(1, ChronoUnit.MICROS))
                .reason()
                .name())
        .isEqualTo("JURISDICTION_UNKNOWN");
    assertThat(eligibility.evaluate(student.id(), CORE_ASSESSMENT, verifiedAt).reason().name())
        .isEqualTo("POLICY_UNKNOWN");
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("POLICY_UNKNOWN");
    String policy = create(admin, 1);
    publish(admin, policy);
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("AGE_GROUP_UNKNOWN");
    problem(
        call(student, "PUT", BASE + "/student/age-group", age(policy)),
        409,
        "CONSENT_POLICY_UNAVAILABLE");
    enable(admin);
    body(call(student, "PUT", BASE + "/student/age-group", age(policy)), 200);
    String link = link(student, parent);
    String key = UUID.randomUUID().toString(), endpoint = grantPath(student);
    JsonNode given =
        body(
                request(
                    parent,
                    "POST",
                    endpoint,
                    grant(policy, "CORE_ASSESSMENT"),
                    key,
                    parent.tenant()),
                201)
            .get(0);
    String id = given.path("id").asString();
    assertThat(given.path("guardianLinkId").asString()).isEqualTo(link);
    assertThat(given.path("guardianEmailVerifiedAt").asString()).isNotBlank();
    assertThat(given.path("relationshipAssertion").asString()).contains("Tôi xác nhận");
    assertThat(given.path("policyVersion").asInt()).isEqualTo(1);
    assertThat(
            body(
                    request(
                        parent,
                        "POST",
                        endpoint,
                        grant(policy, "CORE_ASSESSMENT"),
                        key,
                        parent.tenant()),
                    201)
                .get(0))
        .isEqualTo(given);
    problem(
        request(parent, "POST", endpoint, grant(policy, "RESEARCH"), key, parent.tenant()),
        409,
        "IDEMPOTENCY_KEY_REUSED");
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("CONSENT_VALID");
    for (ProcessingPurpose purpose : List.of(RESEARCH, MODEL_TRAINING, OPTIONAL_TELEMETRY)) {
      assertThat(decision(student, purpose)).isEqualTo("CONSENT_MISSING");
      String optIn =
          body(call(parent, "POST", endpoint, grant(policy, purpose.name())), 201)
              .get(0)
              .path("id")
              .asString();
      assertThat(decision(student, purpose)).isEqualTo("CONSENT_VALID");
      body(call(parent, "POST", BASE + "/grants/" + optIn + "/withdraw", Map.of()), 200);
      assertThat(decision(student, purpose)).isEqualTo("CONSENT_WITHDRAWN");
    }
    body(call(parent, "POST", BASE + "/grants/" + id + "/withdraw", Map.of()), 200);
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("CONSENT_WITHDRAWN");
    problem(
        call(parent, "POST", BASE + "/grants/" + id + "/withdraw", Map.of()),
        409,
        "CONSENT_STATE_CONFLICT");
    assertThat(
            jdbc.queryForList(
                "SELECT action FROM platform.audit_trail WHERE target_id=?", String.class, id))
        .containsExactlyInAnyOrder("GUARDIAN_CONSENT_GRANTED", "GUARDIAN_CONSENT_WITHDRAWN");
    body(call(parent, "POST", endpoint, grant(policy, "CORE_ASSESSMENT")), 201);
    String replacement = create(admin, 2);
    publish(admin, replacement);
    body(call(student, "PUT", BASE + "/student/age-group", age(replacement)), 200);
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("CONSENT_MISSING");
  }

  @Test
  void consentViewsExposeEmptyForbiddenAndUpdatedStatesToBothPortals() throws Exception {
    Account admin = admin(), student = register("LEARNING"), parent = register("PARENTING");
    String childPath = BASE + "/children/" + student.id();
    String studentPath = BASE + "/student";
    residency(student);

    problem(call(parent, "GET", childPath, null), 404, "CONSENT_NOT_FOUND");
    problem(call(parent, "GET", studentPath, null), 403, "ACCESS_DENIED");
    link(student, parent);

    JsonNode emptyChild = body(call(parent, "GET", childPath, null), 200);
    JsonNode emptyStudent = body(call(student, "GET", studentPath, null), 200);
    for (JsonNode view : List.of(emptyChild, emptyStudent)) {
      assertThat(view.path("enforcementActive").asBoolean(true)).isFalse();
      assertThat(view.path("policy").isNull()).isTrue();
      assertThat(view.path("grants").isArray()).isTrue();
      assertThat(view.path("grants").size()).isZero();
    }

    String policy = create(admin, 1);
    publish(admin, policy);
    enable(admin);
    JsonNode ageOptions = body(call(student, "GET", studentPath, null), 200);
    assertThat(ageOptions.path("enforcementActive").asBoolean()).isTrue();
    assertThat(ageOptions.path("ageGroupCode").isNull()).isTrue();
    assertThat(ageOptions.path("policy").path("ageGroups").get(0).path("code").asString())
        .isEqualTo("NEEDS_GUARDIAN");

    JsonNode invalidAge =
        problem(
            call(
                student,
                "PUT",
                studentPath + "/age-group",
                Map.of("policyId", policy, "ageGroupCode", "UNKNOWN")),
            422,
            "VALIDATION_ERROR");
    assertThat(invalidAge.path("errors").get(0).path("field").asString())
        .isEqualTo("/ageGroupCode");
    body(call(student, "PUT", studentPath + "/age-group", age(policy)), 200);

    JsonNode granted =
        body(call(parent, "POST", grantPath(student), grant(policy, "CORE_ASSESSMENT")), 201)
            .get(0);
    String grantId = granted.path("id").asString();
    assertThat(granted.path("status").asString()).isEqualTo("ACTIVE");
    JsonNode child = body(call(parent, "GET", childPath, null), 200);
    JsonNode studentStatus = body(call(student, "GET", studentPath, null), 200);
    assertThat(child.path("policy").path("id").asString()).isEqualTo(policy);
    assertThat(child.path("grants").get(0).path("id").asString()).isEqualTo(grantId);
    assertThat(studentStatus.path("ageGroupCode").asString()).isEqualTo("NEEDS_GUARDIAN");
    assertThat(studentStatus.path("grants").get(0).path("status").asString()).isEqualTo("ACTIVE");
    assertThat(studentStatus.path("grants").get(0).path("guardianEmailVerifiedAt").isNull())
        .isTrue();

    String grantPath = BASE + "/grants/" + grantId;
    JsonNode withdrawn = body(call(parent, "POST", grantPath + "/withdraw", Map.of()), 200);
    assertThat(withdrawn.path("status").asString()).isEqualTo("WITHDRAWN");
    JsonNode disputed =
        body(
            call(
                student, "POST", grantPath + "/disputes", Map.of("reason", "Cần kiểm tra quan hệ")),
            200);
    assertThat(disputed.path("status").asString()).isEqualTo("DISPUTED");
    assertThat(
            body(call(parent, "GET", childPath, null), 200)
                .path("grants")
                .get(0)
                .path("status")
                .asString())
        .isEqualTo("DISPUTED");
  }

  @Test
  void refusesPartialEvidenceCrossStudentTenantAndInactiveLink() throws Exception {
    Account admin = admin(), student = register("LEARNING"), parent = register("PARENTING");
    String policy = create(admin, 1);
    publish(admin, policy);
    residency(student);
    String endpoint = grantPath(student);
    Object body = grant(policy, "CORE_ASSESSMENT");
    problem(call(parent, "POST", endpoint, body), 404, "CONSENT_NOT_FOUND");
    problem(
        call(
            student,
            "POST",
            endpoint,
            Map.of(
                "policyId",
                policy,
                "purposes",
                List.of("CORE_ASSESSMENT"),
                "studentConsentV1",
                true)),
        403,
        "ACCESS_DENIED");
    body(
        call(
            student, "POST", LINKS + "/student/invitations", Map.of("parentEmail", parent.email())),
        201);
    problem(call(parent, "POST", endpoint, body), 404, "CONSENT_NOT_FOUND");
    problem(call(student, "POST", endpoint, body), 403, "ACCESS_DENIED");
    problem(call(register("TEACHING"), "POST", endpoint, body), 403, "ACCESS_DENIED");
    String link = accept(parent);
    problem(call(parent, "POST", grantPath(register("LEARNING")), body), 404, "CONSENT_NOT_FOUND");
    problem(
        request(parent, "POST", endpoint, body, UUID.randomUUID().toString(), student.tenant()),
        403,
        "CROSS_TENANT_ACCESS_DENIED");
    JsonNode absentAssertion =
        problem(
            call(
                parent,
                "POST",
                endpoint,
                Map.of(
                    "policyId",
                    policy,
                    "purposes",
                    List.of("CORE_ASSESSMENT"),
                    "studentConsentV1",
                    true)),
            422,
            "VALIDATION_ERROR");
    assertThat(absentAssertion.path("errors").get(0).path("field").asString())
        .isEqualTo("/relationshipAssertion");
    problem(call(parent, "POST", endpoint, grant(policy)), 422, "VALIDATION_ERROR");
    Instant verified =
        jdbc.queryForObject(
                "SELECT email_verified_at FROM identity.accounts WHERE id=?",
                java.sql.Timestamp.class,
                parent.id())
            .toInstant();
    jdbc.update("UPDATE identity.accounts SET email_verified_at=NULL WHERE id=?", parent.id());
    problem(call(parent, "POST", endpoint, body), 403, "FORBIDDEN");
    jdbc.update(
        "UPDATE identity.accounts SET email_verified_at=? WHERE id=?",
        java.sql.Timestamp.from(verified),
        parent.id());
    body(call(parent, "POST", LINKS + "/" + link + "/revoke", Map.of()), 200);
    problem(call(parent, "POST", endpoint, body), 404, "CONSENT_NOT_FOUND");
    assertThat(jdbc.queryForObject("SELECT count(*) FROM consent.guardian_consents", Integer.class))
        .isZero();
  }

  @Test
  void disclosureUsesLegacyGuardianAccessWithEnforcementOff() throws Exception {
    Account student = register("LEARNING"), parent = register("PARENTING");
    assertThat(eligibility.isEnforcementActive()).isFalse();
    assertThat(decision(student, GUARDIAN_DISCLOSURE)).isEqualTo("JURISDICTION_UNKNOWN");
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
    String linkId = link(student, parent);
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isTrue();

    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, 'CHILD_PROGRESS_READ', 'DENY')
        """,
        parent.id(),
        parent.tenant());
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id=? AND workspace_id=?",
        parent.id(),
        parent.tenant());
    body(call(parent, "POST", LINKS + "/" + linkId + "/revoke", Map.of()), 200);
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
  }

  @Test
  void disputesAreImmediateTerminalAndDisclosureIsBoundToCurrentGuardian() throws Exception {
    Account admin = admin(), student = register("LEARNING"), parent = register("PARENTING");
    Account other = register("PARENTING"), stranger = register("LEARNING");
    String policy = create(admin, 1);
    publish(admin, policy);
    residency(student);
    enable(admin);
    assertThat(eligibility.isEnforcementActive()).isTrue();
    body(call(student, "PUT", BASE + "/student/age-group", age(policy)), 200);
    String parentLink = link(student, parent);
    link(student, other);
    assertThat(decision(student, GUARDIAN_DISCLOSURE)).isEqualTo("CONSENT_MISSING");
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
    String id =
        body(call(parent, "POST", grantPath(student), grant(policy, "GUARDIAN_DISCLOSURE")), 201)
            .get(0)
            .path("id")
            .asString();
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isTrue();
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, 'CHILD_PROGRESS_READ', 'DENY')
        """,
        parent.id(),
        parent.tenant());
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id=? AND workspace_id=?",
        parent.id(),
        parent.tenant());
    assertThat(disclosure.canDisclose(other.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
    assertThat(disclosure.canDisclose(parent.context(), stranger.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
    assertThat(
            disclosure.canDisclose(
                new TenantContext(other.tenant(), parent.id(), "test"),
                student.id(),
                GUARDIAN_DISCLOSURE))
        .isFalse();
    String dispute = BASE + "/grants/" + id + "/disputes";
    problem(call(stranger, "POST", dispute, Map.of("reason", "Lý do")), 404, "CONSENT_NOT_FOUND");
    body(call(student, "POST", dispute, Map.of("reason", "Cần kiểm tra quan hệ")), 200);
    assertThat(decision(student, GUARDIAN_DISCLOSURE)).isEqualTo("CONSENT_DISPUTED");
    assertThat(disclosure.canDisclose(parent.context(), student.id(), GUARDIAN_DISCLOSURE))
        .isFalse();
    problem(
        call(student, "POST", dispute, Map.of("reason", "Lý do khác")),
        409,
        "CONSENT_STATE_CONFLICT");
    problem(
        call(parent, "POST", grantPath(student), grant(policy, "GUARDIAN_DISCLOSURE")),
        409,
        "CONSENT_STATE_CONFLICT");
    String otherGrant =
        body(call(other, "POST", grantPath(student), grant(policy, "CORE_ASSESSMENT")), 201)
            .get(0)
            .path("id")
            .asString();
    body(
        call(
            other,
            "POST",
            BASE + "/grants/" + otherGrant + "/disputes",
            Map.of("reason", "Cần kiểm tra")),
        200);
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("CONSENT_DISPUTED");
    body(call(parent, "POST", grantPath(student), grant(policy, "CORE_ASSESSMENT")), 201);
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("CONSENT_VALID");
    body(call(parent, "POST", LINKS + "/" + parentLink + "/revoke", Map.of()), 200);
    assertThat(decision(student, CORE_ASSESSMENT)).isEqualTo("CONSENT_DISPUTED");
  }

  @Test
  void concurrentGrantsCreateOneEvidenceRow() throws Exception {
    Account admin = admin(), student = register("LEARNING"), parent = register("PARENTING");
    String policy = create(admin, 1);
    publish(admin, policy);
    residency(student);
    link(student, parent);
    ExecutorService workers = Executors.newFixedThreadPool(2);
    try {
      Callable<Integer> grant =
          () ->
              call(parent, "POST", grantPath(student), grant(policy, "CORE_ASSESSMENT"))
                  .statusCode();
      Future<Integer> left = workers.submit(grant);
      Future<Integer> right = workers.submit(grant);
      assertThat(List.of(left.get(20, TimeUnit.SECONDS), right.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(201, 409);
    } finally {
      workers.shutdownNow();
    }
    assertThat(jdbc.queryForObject("SELECT count(*) FROM consent.guardian_consents", Integer.class))
        .isEqualTo(1);
  }

  private Account register(String intent) throws Exception {
    String email = "tm185-" + UUID.randomUUID() + "@example.test";
    return account(
        body(
            TestAccounts.registerVerified(http, port, emailVerification, email, PASSWORD, intent),
            200));
  }

  private Account admin() throws Exception {
    Account initial = register("LEARNING");
    jdbc.update(
        """
        UPDATE identity.memberships SET role='SYSTEM_ADMIN', workspace_id=(
            SELECT id FROM organization.workspaces WHERE type='PLATFORM' LIMIT 1)
        WHERE account_id=?
        """,
        initial.id());
    return account(
        body(
            call(
                null,
                "POST",
                "/api/v1/auth/login",
                Map.of("email", initial.email(), "password", PASSWORD)),
            200));
  }

  private Account account(JsonNode session) {
    JsonNode user = session.path("user");
    return new Account(
        UUID.fromString(user.path("id").asString()),
        user.path("email").asString(),
        session.path("accessToken").asString(),
        UUID.fromString(user.path("memberships").get(0).path("workspaceId").asString()));
  }

  private String create(Account admin, int version) throws Exception {
    return body(
            call(admin, "POST", BASE + "/policies", draft(version, Instant.now().minusSeconds(60))),
            201)
        .path("id")
        .asString();
  }

  private JsonNode publish(Account admin, String policy) throws Exception {
    return body(
        call(
            admin,
            "POST",
            BASE + "/policies/" + policy + "/publish",
            Map.of("approvalReference", APPROVAL)),
        200);
  }

  private void enable(Account admin) throws Exception {
    HttpResponse<String> current = call(admin, "GET", FLAGS + "/" + FLAG, null);
    int revision =
        current.statusCode() == 404
            ? body(
                    call(
                        admin,
                        "POST",
                        FLAGS,
                        Map.of("key", FLAG, "name", "Kiểm thử", "reason", APPROVAL)),
                    201)
                .path("revision")
                .asInt()
            : body(current, 200).path("revision").asInt();
    body(
        call(
            admin,
            "PUT",
            FLAGS + "/" + FLAG + "/rules",
            Map.of(
                "expectedRevision",
                revision,
                "environment",
                "TEST",
                "state",
                "ON",
                "reason",
                APPROVAL)),
        200);
  }

  private Instant residency(Account student) {
    // The evaluator uses JVM time. Bind the fixture at PostgreSQL's timestamp precision.
    Instant verifiedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    jdbc.update(
        """
        INSERT INTO consent.student_jurisdictions (student_account_id, jurisdiction, verification_source, verified_at)
        VALUES (?, ?, 'TEST_FIXTURE', ?)
        """,
        student.id(),
        JURISDICTION,
        verifiedAt.atOffset(ZoneOffset.UTC));
    return verifiedAt;
  }

  private String decision(Account student, ProcessingPurpose purpose) {
    return eligibility.evaluate(student.id(), purpose, Instant.now()).reason().name();
  }

  private String link(Account student, Account guardian) throws Exception {
    body(
        call(
            student,
            "POST",
            LINKS + "/student/invitations",
            Map.of("parentEmail", guardian.email())),
        201);
    return accept(guardian);
  }

  private String accept(Account guardian) throws Exception {
    return body(
            call(
                guardian,
                "POST",
                LINKS + "/accept",
                Map.of("secret", mailbox.codes.get(guardian.email()))),
            200)
        .path("linkId")
        .asString();
  }

  private static Map<String, String> age(String policyId) {
    return Map.of("policyId", policyId, "ageGroupCode", "NEEDS_GUARDIAN");
  }

  private static String grantPath(Account student) {
    return BASE + "/children/" + student.id() + "/grants";
  }

  private HttpResponse<String> call(Account account, String method, String path, Object body)
      throws Exception {
    return request(
        account,
        method,
        path,
        body,
        UUID.randomUUID().toString(),
        account == null ? null : account.tenant());
  }

  private HttpResponse<String> request(
      Account account, String method, String path, Object body, String key, UUID tenant)
      throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", key);
    if (account != null)
      builder
          .header("Authorization", "Bearer " + account.token())
          .header("X-Tenant-Id", tenant.toString());
    return http.send(
        builder
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private JsonNode body(HttpResponse<String> response, int status) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    return status == 204 ? null : json.readTree(response.body()).path("data");
  }

  private JsonNode problem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    JsonNode error = json.readTree(response.body());
    assertThat(error.path("code").asString()).isEqualTo(code);
    return error;
  }
}
