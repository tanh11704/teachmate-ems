package com.ems.teachmate.guardian;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.guardian.application.port.in.GuardianAccessUseCase;
import com.ems.teachmate.guardian.application.port.out.GuardianInvitationMailer;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.*;

@Import({TestcontainersConfiguration.class, GuardianLinkIntegrationTests.MailConfiguration.class})
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GuardianLinkIntegrationTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired GuardianAccessUseCase access;
  @Autowired TestMailbox mailbox;
  @Autowired RecordingAccountMailer accountMail;
  private final HttpClient client = HttpClient.newHttpClient();
  private static final String BASE = "/api/v1/guardian-links";

  // Test double captures messages only in memory; production delivery is exclusively SMTP.
  @TestConfiguration
  static class MailConfiguration {
    @Bean
    @Primary
    TestMailbox guardianTestMailbox() {
      return new TestMailbox();
    }
  }

  static class TestMailbox implements GuardianInvitationMailer {
    private final Map<String, Delivery> deliveries = new ConcurrentHashMap<>();

    public boolean send(String email, String name, String url, String code, Instant expiry) {
      if (email.startsWith("smtp-fail-")) return false;
      deliveries.put(email, new Delivery(url.substring(url.indexOf("?token=") + 7), code));
      return true;
    }

    Delivery get(String email) {
      return deliveries.get(email);
    }
  }

  private record Delivery(String token, String code) {
    @Override
    public String toString() {
      return "Delivery[redacted]";
    }
  }

  private record Account(String token, String id, String tenant, String email) {
    @Override
    public String toString() {
      return "Account[test]";
    }
  }

  @Test
  void onlyLinkedChildIsVisibleAndRevocationKeepsHistoryAndSupportsRelinking() throws Exception {
    Account student = register("LEARNING"),
        other = register("LEARNING"),
        parent = register("PARENTING");
    JsonNode issued = invite(student, parent.email());
    assertThat(issued.has("code")).isFalse();
    assertThat(issued.has("acceptUrl")).isFalse();
    Delivery mail = mailbox.get(parent.email());
    JsonNode linked = data(accept(parent, mail.code()));
    String linkId = linked.path("linkId").asString();
    JsonNode activeLinks = data(call("GET", BASE + "/student", null, student)).path("links");
    assertThat(activeLinks.get(0).path("counterpartAccountId").asString()).isEqualTo(parent.id());
    assertThat(data(call("GET", BASE + "/student", null, other)).path("links").size()).isZero();
    JsonNode children = data(call("GET", BASE + "/children", null, parent));
    assertThat(children.size()).isEqualTo(1);
    assertThat(children.get(0).path("studentId").asString()).isEqualTo(student.id());
    assertThat(children.toString()).doesNotContain(other.id());
    assertThat(access.canReadStudent(context(parent), UUID.fromString(student.id()))).isTrue();
    problem(
        call("GET", BASE + "/children/" + other.id(), null, parent),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
    problem(
        call("GET", BASE + "/children/" + UUID.randomUUID(), null, parent),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
    Account stranger = register("PARENTING");
    problem(
        call("POST", BASE + "/" + linkId + "/revoke", Map.of(), stranger),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
    data(call("POST", BASE + "/" + linkId + "/revoke", Map.of("reason", "Lý do mẫu"), parent));
    JsonNode revokedLinks = data(call("GET", BASE + "/student", null, student)).path("links");
    assertThat(revokedLinks.get(0).path("counterpartAccountId").isNull()).isTrue();
    assertThat(data(call("GET", BASE + "/children", null, parent)).size()).isZero();
    problem(
        call("GET", BASE + "/children/" + student.id(), null, parent),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
    assertThat(access.canReadStudent(context(parent), UUID.fromString(student.id()))).isFalse();
    JsonNode history = data(call("GET", BASE + "/parent/history", null, parent));
    assertThat(history.get(0).path("status").asString()).isEqualTo("REVOKED");
    assertThat(history.get(0).path("revokedByRole").asString()).isEqualTo("PARENT");
    assertThat(history.get(0).path("reason").asString()).isEqualTo("Lý do mẫu");
    assertThat(history.get(0).path("revokedAt").asString()).isNotBlank();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from guardian.links where id=?::uuid", Integer.class, linkId))
        .isEqualTo(1);
    problem(
        call("POST", BASE + "/" + linkId + "/revoke", Map.of(), parent),
        409,
        "GUARDIAN_LINK_STATE_CONFLICT");
    invite(student, parent.email());
    data(accept(parent, mailbox.get(parent.email()).token()));
    assertThat(data(call("GET", BASE + "/parent/history", null, parent)).size()).isEqualTo(2);
    problem(
        accept(parent, mailbox.get(parent.email()).token()),
        409,
        "GUARDIAN_INVITATION_UNAVAILABLE");
  }

  @Test
  void expiredWrongEmailSupersededAndRevokedSecretsNeverGrantAccess() throws Exception {
    Account student = register("LEARNING"),
        parent = register("PARENTING"),
        wrong = register("PARENTING");
    JsonNode issued = invite(student, parent.email());
    Delivery original = mailbox.get(parent.email());
    problem(accept(wrong, original.code()), 403, "GUARDIAN_INVITATION_EMAIL_MISMATCH");
    jdbc.update(
        "update guardian.link_invitations set expires_at=now()-interval '1 minute' where id=?::uuid",
        issued.path("invitation").path("id").asString());
    problem(accept(parent, original.token()), 410, "GUARDIAN_INVITATION_EXPIRED");
    assertThat(access.canReadStudent(context(parent), UUID.fromString(student.id()))).isFalse();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from guardian.links where student_account_id=?::uuid",
                Integer.class,
                student.id()))
        .isZero();
    invite(student, parent.email());
    Delivery pending = mailbox.get(parent.email());
    invite(student, parent.email());
    problem(accept(parent, pending.code()), 409, "GUARDIAN_INVITATION_UNAVAILABLE");
    JsonNode latest =
        data(call("GET", BASE + "/student", null, student)).path("invitations").get(0);
    data(
        call(
            "DELETE",
            BASE + "/student/invitations/" + latest.path("id").asString(),
            null,
            student));
    problem(
        accept(parent, mailbox.get(parent.email()).code()), 409, "GUARDIAN_INVITATION_UNAVAILABLE");
    problem(accept(parent, "{{UNKNOWN_EMAIL_CODE}}"), 404, "GUARDIAN_INVITATION_NOT_FOUND");
  }

  @Test
  void studentRevocationAndSuspensionTakeEffectWithSameJwtAndInactiveStudentIsHidden()
      throws Exception {
    Account student = register("LEARNING"), parent = register("PARENTING");
    invite(student, parent.email());
    String link =
        data(accept(parent, mailbox.get(parent.email()).code())).path("linkId").asString();
    jdbc.update(
        "update identity.memberships set status='SUSPENDED' where account_id=?::uuid", parent.id());
    problem(call("GET", BASE + "/children", null, parent), 403, "ACCESS_DENIED");
    assertThat(access.canReadStudent(context(parent), UUID.fromString(student.id()))).isFalse();
    jdbc.update(
        "update identity.memberships set status='ACTIVE' where account_id=?::uuid", parent.id());
    jdbc.update("update identity.accounts set status='SUSPENDED' where id=?::uuid", student.id());
    assertThat(data(call("GET", BASE + "/children", null, parent)).size()).isZero();
    assertThat(access.canReadStudent(context(parent), UUID.fromString(student.id()))).isFalse();
    jdbc.update("update identity.accounts set status='ACTIVE' where id=?::uuid", student.id());
    data(call("POST", BASE + "/" + link + "/revoke", Map.of(), student));
    problem(
        call("GET", BASE + "/children/" + student.id(), null, parent),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
    assertThat(
            data(call("GET", BASE + "/parent/history", null, parent))
                .get(0)
                .path("revokedByRole")
                .asString())
        .isEqualTo("STUDENT");
  }

  @Test
  void validationTenantAndRoleBoundaries() throws Exception {
    Account student = register("LEARNING"), parent = register("PARENTING");
    HttpResponse<String> invalid =
        call("POST", BASE + "/student/invitations", Map.of("parentEmail", "bad-email"), student);
    problem(invalid, 422, "VALIDATION_ERROR");
    assertThat(invalid.body()).contains("/parentEmail");
    problem(accept(parent, " "), 422, "VALIDATION_ERROR");
    problem(call("GET", BASE + "/children", null, student), 403, "ACCESS_DENIED");
    problem(call("GET", BASE + "/student", null, parent), 403, "ACCESS_DENIED");
    problem(
        request(
            "GET", BASE + "/children", null, parent.token(), null, UUID.randomUUID().toString()),
        400,
        "TENANT_CONTEXT_REQUIRED");
    problem(
        request(
            "GET",
            BASE + "/children",
            null,
            parent.token(),
            UUID.randomUUID().toString(),
            UUID.randomUUID().toString()),
        403,
        "CROSS_TENANT_ACCESS_DENIED");
    problem(
        call(
            "POST", BASE + "/student/invitations", Map.of("parentEmail", student.email()), student),
        403,
        "GUARDIAN_ACTION_NOT_ALLOWED");
  }

  @Test
  void smtpFailureRollsBackIssuanceAndDoesNotReturnSecrets() throws Exception {
    Account student = register("LEARNING");
    HttpResponse<String> response =
        call(
            "POST",
            BASE + "/student/invitations",
            Map.of("parentEmail", "smtp-fail-" + UUID.randomUUID() + "@example.test"),
            student);
    problem(response, 503, "GUARDIAN_MAIL_UNAVAILABLE");
    assertThat(response.body()).doesNotContain("token=", "acceptUrl", "codeHash", "tokenHash");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from guardian.link_invitations where student_account_id=?::uuid",
                Integer.class,
                student.id()))
        .isZero();
  }

  @Test
  void concurrentAcceptsCreateExactlyOneActiveRowAndStoreOnlyHashes() throws Exception {
    Account student = register("LEARNING"), parent = register("PARENTING");
    JsonNode issued = invite(student, parent.email());
    Delivery mail = mailbox.get(parent.email());
    String id = issued.path("invitation").path("id").asString();
    Map<String, Object> hashes =
        jdbc.queryForMap(
            "select token_hash,code_hash from guardian.link_invitations where id=?::uuid", id);
    assertThat(hashes.get("token_hash").toString()).hasSize(64).isNotEqualTo(mail.token());
    assertThat(hashes.get("code_hash").toString()).hasSize(64).isNotEqualTo(mail.code());
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      CountDownLatch start = new CountDownLatch(1);
      Callable<Integer> task =
          () -> {
            start.await();
            return accept(parent, mail.code()).statusCode();
          };
      Future<Integer> a = executor.submit(task), b = executor.submit(task);
      start.countDown();
      assertThat(List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(200, 409);
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from guardian.links where student_account_id=?::uuid and status='ACTIVE'",
                Integer.class,
                student.id()))
        .isEqualTo(1);
  }

  @Test
  void idempotencyReplaysWithoutResendingAndRejectsDifferentPayload() throws Exception {
    Account student = register("LEARNING"), parent = register("PARENTING");
    String key = UUID.randomUUID().toString();
    HttpResponse<String> a =
        request(
            "POST",
            BASE + "/student/invitations",
            Map.of("parentEmail", parent.email()),
            student.token(),
            student.tenant(),
            key);
    data(a);
    Delivery first = mailbox.get(parent.email());
    HttpResponse<String> b =
        request(
            "POST",
            BASE + "/student/invitations",
            Map.of("parentEmail", parent.email()),
            student.token(),
            student.tenant(),
            key);
    assertThat(data(a)).isEqualTo(data(b));
    assertThat(mailbox.get(parent.email())).isSameAs(first);
    problem(
        request(
            "POST",
            BASE + "/student/invitations",
            Map.of("parentEmail", "different@example.test"),
            student.token(),
            student.tenant(),
            key),
        409,
        "IDEMPOTENCY_KEY_REUSED");
    String acceptKey = UUID.randomUUID().toString();
    HttpResponse<String> accepted =
        request(
            "POST",
            BASE + "/accept",
            Map.of("secret", first.code()),
            parent.token(),
            parent.tenant(),
            acceptKey);
    JsonNode linked = data(accepted);
    assertThat(
            data(
                request(
                    "POST",
                    BASE + "/accept",
                    Map.of("secret", first.code()),
                    parent.token(),
                    parent.tenant(),
                    acceptKey)))
        .isEqualTo(linked);
    data(call("POST", BASE + "/" + linked.path("linkId").asString() + "/revoke", Map.of(), parent));
    problem(
        request(
            "POST",
            BASE + "/accept",
            Map.of("secret", first.code()),
            parent.token(),
            parent.tenant(),
            acceptKey),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
    invite(student, parent.email());
    data(accept(parent, mailbox.get(parent.email()).code()));
    problem(
        request(
            "POST",
            BASE + "/accept",
            Map.of("secret", first.code()),
            parent.token(),
            parent.tenant(),
            acceptKey),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
  }

  @Test
  void schoolInvitesOnlyCurrentStudentsInOrganizationAndManagerRole() throws Exception {
    Account teacher = register("TEACHING"),
        student = register("LEARNING"),
        parent = register("PARENTING"),
        other = register("TEACHING");
    JsonNode organization =
        data(
            call(
                "POST",
                "/api/v1/organizations",
                Map.of(
                    "name",
                    "Trường kiểm thử",
                    "slug",
                    "guardian-" + UUID.randomUUID().toString().substring(0, 8)),
                teacher));
    String org = organization.path("id").asString();
    teacher = login(teacher, org);
    JsonNode classroom =
        data(
            call(
                "POST",
                "/api/v1/classrooms",
                Map.of("name", "Lớp kiểm thử", "subject", "Toán"),
                teacher));
    String classId = classroom.path("id").asString();
    String code = classroom.path("joinCode").asString();
    JsonNode enrollment =
        data(
            call(
                "POST",
                "/api/v1/classrooms/join",
                Map.of("classroomId", classId, "code", code),
                student));
    Map<String, Object> payload =
        Map.of(
            "classroomId",
            classId,
            "enrollmentId",
            enrollment.path("id").asString(),
            "parentEmail",
            parent.email());
    JsonNode issued = data(call("POST", BASE + "/school/invitations", payload, teacher));
    String invitationId = issued.path("invitation").path("id").asString();
    JsonNode schoolInvitations = data(call("GET", BASE + "/school/invitations", null, teacher));
    assertThat(schoolInvitations.size()).isEqualTo(1);
    assertThat(schoolInvitations.get(0).path("initiatorType").asString()).isEqualTo("SCHOOL");
    data(call("DELETE", BASE + "/school/invitations/" + invitationId, null, teacher));
    problem(
        accept(parent, mailbox.get(parent.email()).code()), 409, "GUARDIAN_INVITATION_UNAVAILABLE");
    data(call("POST", BASE + "/school/invitations", payload, teacher));
    data(accept(parent, mailbox.get(parent.email()).code()));
    assertThat(data(call("GET", BASE + "/children", null, parent)).size()).isEqualTo(1);
    data(call("GET", BASE + "/children/" + student.id(), null, parent));
    problem(call("POST", BASE + "/school/invitations", payload, other), 403, "ACCESS_DENIED");
    // Even granting the action permission never makes a personal workspace a school.
    jdbc.update(
        "insert into identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) values (?::uuid,?::uuid,'GUARDIAN_LINK_SCHOOL_INVITE','GRANT')",
        other.id(),
        other.tenant());
    problem(
        call("POST", BASE + "/school/invitations", payload, other),
        403,
        "GUARDIAN_ACTION_NOT_ALLOWED");
    Account secondOwner = register("TEACHING");
    String secondOrg =
        data(call(
                "POST",
                "/api/v1/organizations",
                Map.of(
                    "name",
                    "Trường khác",
                    "slug",
                    "guardian-" + UUID.randomUUID().toString().substring(0, 8)),
                secondOwner))
            .path("id")
            .asString();
    secondOwner = login(secondOwner, secondOrg);
    problem(
        call("POST", BASE + "/school/invitations", payload, secondOwner),
        404,
        "GUARDIAN_STUDENT_NOT_FOUND");
    data(
        call(
            "POST",
            "/api/v1/classrooms/"
                + classId
                + "/enrollments/"
                + enrollment.path("id").asString()
                + "/remove",
            Map.of(),
            teacher));
    problem(
        call("POST", BASE + "/school/invitations", payload, teacher),
        404,
        "GUARDIAN_STUDENT_NOT_FOUND");
  }

  @Test
  void studentRevocationCancelsPendingInvitationsEvenWhenParentAccountIsInactive()
      throws Exception {
    Account student = register("LEARNING"), parent = register("PARENTING");
    invite(student, parent.email());
    String link =
        data(accept(parent, mailbox.get(parent.email()).code())).path("linkId").asString();
    jdbc.update("update identity.accounts set status='SUSPENDED' where id=?::uuid", parent.id());
    invite(student, parent.email());
    Delivery pending = mailbox.get(parent.email());
    data(call("POST", BASE + "/" + link + "/revoke", Map.of(), student));
    jdbc.update("update identity.accounts set status='ACTIVE' where id=?::uuid", parent.id());
    problem(accept(parent, pending.code()), 409, "GUARDIAN_INVITATION_UNAVAILABLE");
  }

  private TenantContext context(Account a) {
    return new TenantContext(UUID.fromString(a.tenant()), UUID.fromString(a.id()), "guardian-test");
  }

  private JsonNode invite(Account student, String email) throws Exception {
    return data(call("POST", BASE + "/student/invitations", Map.of("parentEmail", email), student));
  }

  private HttpResponse<String> accept(Account a, String secret) throws Exception {
    return call("POST", BASE + "/accept", Map.of("secret", secret), a);
  }

  private Account register(String intent) throws Exception {
    String email = "guardian-" + UUID.randomUUID() + "@example.test";
    return account(
        data(
            TestAccounts.registerVerified(
                client, port, accountMail, email, password(email), intent)),
        null);
  }

  private String password(String email) {
    return "Test!Aa1-" + email.substring(0, email.indexOf('@'));
  }

  private Account login(Account a, String tenant) throws Exception {
    return account(
        data(
            request(
                "POST",
                "/api/v1/auth/login",
                Map.of("email", a.email(), "password", password(a.email())),
                null,
                null,
                UUID.randomUUID().toString())),
        tenant);
  }

  private Account account(JsonNode node, String tenant) {
    JsonNode user = node.path("user");
    return new Account(
        node.path("accessToken").asString(),
        user.path("id").asString(),
        tenant == null ? user.path("memberships").get(0).path("workspaceId").asString() : tenant,
        user.path("email").asString());
  }

  private HttpResponse<String> call(String method, String path, Object body, Account a)
      throws Exception {
    return request(method, path, body, a.token(), a.tenant(), UUID.randomUUID().toString());
  }

  private HttpResponse<String> request(
      String method, String path, Object body, String token, String tenant, String key)
      throws Exception {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", key);
    if (token != null) builder.header("Authorization", "Bearer " + token);
    if (tenant != null) builder.header("X-Tenant-Id", tenant);
    return client.send(
        builder
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    assertThat(response.statusCode()).as("HTTP response: %s", response.body()).isBetween(200, 201);
    return json.readTree(response.body()).path("data");
  }

  private void problem(HttpResponse<String> response, int status, String code) throws Exception {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    JsonNode p = json.readTree(response.body());
    assertThat(p.path("code").asString()).isEqualTo(code);
    assertThat(p.path("correlationId").asString()).isNotBlank();
  }
}
