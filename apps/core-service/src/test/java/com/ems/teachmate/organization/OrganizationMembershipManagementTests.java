package com.ems.teachmate.organization;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizationMembershipManagementTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  private static final String MEMBERS = "/api/v1/organizations/current/members";

  @Test
  void existingTokenUsesPromotedDemotedSuspendedAndReactivatedPermissions() throws Exception {
    Fixture f = fixture();
    assertProblem(
        request(
            "GET",
            "/api/v1/organizations/current/invitations",
            null,
            f.member().token(),
            f.workspace()),
        403,
        "ACCESS_DENIED");
    assertThat(change(f, "role", "ORG_MANAGER", "Phân công quản lý").statusCode()).isEqualTo(200);
    assertThat(
            request(
                    "GET",
                    "/api/v1/organizations/current/invitations",
                    null,
                    f.member().token(),
                    f.workspace())
                .statusCode())
        .isEqualTo(200);
    assertThat(change(f, "role", "TEACHER", "Trở lại giảng dạy").statusCode()).isEqualTo(200);
    assertProblem(
        request(
            "GET",
            "/api/v1/organizations/current/invitations",
            null,
            f.member().token(),
            f.workspace()),
        403,
        "ACCESS_DENIED");
    assertThat(
            request("GET", "/api/v1/classrooms", null, f.member().token(), f.workspace())
                .statusCode())
        .isEqualTo(200);
    assertThat(change(f, "status", "SUSPENDED", "  Tạm nghỉ  ").statusCode()).isEqualTo(200);
    assertProblem(
        request(
            "GET",
            "/api/v1/organizations/current/invitations",
            null,
            f.member().token(),
            f.workspace()),
        403,
        "ACCESS_DENIED");
    assertProblem(
        request("GET", "/api/v1/classrooms", null, f.member().token(), f.workspace()),
        403,
        "ACCESS_DENIED");
    assertThat(change(f, "status", "ACTIVE", "Quay lại").statusCode()).isEqualTo(200);
    assertThat(
            request("GET", "/api/v1/classrooms", null, f.member().token(), f.workspace())
                .statusCode())
        .isEqualTo(200);
    assertThat(change(f, "role", "ORG_MANAGER", "Quản lý lại").statusCode()).isEqualTo(200);
    assertThat(
            request(
                    "GET",
                    "/api/v1/organizations/current/invitations",
                    null,
                    f.member().token(),
                    f.workspace())
                .statusCode())
        .isEqualTo(200);

    HttpResponse<String> history =
        request(
            "GET",
            MEMBERS + "/" + f.membershipId() + "/history",
            null,
            f.owner().token(),
            f.workspace());
    assertThat(history.statusCode()).isEqualTo(200);
    JsonNode rows = json.readTree(history.body()).path("data");
    assertThat(rows.size()).isEqualTo(5);
    JsonNode suspended = rows.get(2);
    assertThat(suspended.path("actorAccountId").asString()).isEqualTo(f.owner().accountId());
    assertThat(suspended.path("actorEmail").asString()).endsWith("@example.test");
    assertThat(suspended.path("reason").asString()).isEqualTo("Tạm nghỉ");
    assertThat(suspended.path("previousStatus").asString()).isEqualTo("ACTIVE");
    assertThat(suspended.path("newStatus").asString()).isEqualTo("SUSPENDED");
    assertThat(suspended.path("changedAt").asString()).isNotBlank();
    assertThat(rows.get(0).path("changedAt").asString())
        .isGreaterThanOrEqualTo(rows.get(4).path("changedAt").asString());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.membership_changes WHERE workspace_id = ?::uuid AND membership_id = ?::uuid",
                Integer.class,
                f.workspace(),
                f.membershipId()))
        .isEqualTo(5);
    HttpResponse<String> members = request("GET", MEMBERS, null, f.owner().token(), f.workspace());
    assertThat(members.statusCode()).isEqualTo(200);
    assertThat(members.body()).contains(f.membershipId(), "ORG_OWNER", "ORG_MANAGER");
  }

  @Test
  void validationRoleBoundariesAndTenantIsolationUseSafeProblems() throws Exception {
    Fixture f = fixture();
    assertProblem(change(f, "role", "ORG_OWNER", "Chuyển quyền"), 422, "VALIDATION_ERROR");
    assertProblem(change(f, "status", "SUSPENDED", "   "), 422, "VALIDATION_ERROR");
    assertProblem(change(f, "status", "UNKNOWN", "Sai trạng thái"), 400, "INVALID_REQUEST");
    assertProblem(change(f, "status", "LEFT", "Rời tổ chức"), 409, "MEMBER_STATE_CONFLICT");
    assertProblem(
        request("GET", MEMBERS, null, f.member().token(), f.workspace()), 403, "ACCESS_DENIED");
    assertProblem(
        request("GET", MEMBERS, null, f.owner().token(), UUID.randomUUID().toString()),
        403,
        "CROSS_TENANT_ACCESS_DENIED");
    Fixture other = fixture();
    assertProblem(
        request(
            "PUT",
            MEMBERS + "/" + other.membershipId() + "/role",
            "{\"role\":\"REVIEWER\",\"reason\":\"Phân công\"}",
            f.owner().token(),
            f.workspace()),
        404,
        "MEMBER_NOT_FOUND");
    assertProblem(
        request(
            "GET",
            MEMBERS + "/" + other.membershipId() + "/history",
            null,
            f.owner().token(),
            f.workspace()),
        404,
        "MEMBER_NOT_FOUND");
    assertThat(change(f, "role", "ORG_MANAGER", "Quản lý").statusCode()).isEqualTo(200);
    String ownerMembership =
        jdbc.queryForObject(
            "SELECT id::text FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid",
            String.class,
            f.owner().accountId(),
            f.workspace());
    assertProblem(
        request(
            "PUT",
            MEMBERS + "/" + ownerMembership + "/status",
            "{\"status\":\"SUSPENDED\",\"reason\":\"Tạm nghỉ\"}",
            f.member().token(),
            f.workspace()),
        403,
        "MEMBER_CHANGE_NOT_ALLOWED");
    assertProblem(
        change(f, "role", "TEACHER", "Tự đổi", f.member().token()),
        403,
        "MEMBER_CHANGE_NOT_ALLOWED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.membership_changes WHERE workspace_id = ?::uuid",
                Integer.class,
                f.workspace()))
        .isEqualTo(1);
  }

  @Test
  void revokedOwnerCannotRemoveTheRemainingOwner() throws Exception {
    Fixture f = fixture();
    // A second owner gets a token, then loses ownership. Its old JWT must not bypass the guard.
    jdbc.update(
        "UPDATE identity.memberships SET role = 'ORG_OWNER' WHERE id = ?::uuid", f.membershipId());
    HttpResponse<String> loginResponse =
        request(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + f.memberEmail() + "\",\"password\":\"" + f.credential() + "\"}",
            null,
            null);
    Session formerOwner = session(loginResponse);
    jdbc.update(
        "UPDATE identity.memberships SET role = 'TEACHER' WHERE id = ?::uuid", f.membershipId());
    String ownerMembership =
        jdbc.queryForObject(
            "SELECT id::text FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid",
            String.class,
            f.owner().accountId(),
            f.workspace());
    assertProblem(
        request(
            "PUT",
            MEMBERS + "/" + ownerMembership + "/status",
            "{\"status\":\"SUSPENDED\",\"reason\":\"Tạm nghỉ\"}",
            formerOwner.token(),
            f.workspace()),
        403,
        "ACCESS_DENIED");
    assertProblem(
        request(
            "PUT",
            MEMBERS + "/" + ownerMembership + "/role",
            "{\"role\":\"TEACHER\",\"reason\":\"Đổi quyền\"}",
            f.owner().token(),
            f.workspace()),
        403,
        "MEMBER_CHANGE_NOT_ALLOWED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.memberships WHERE workspace_id = ?::uuid AND role = 'ORG_OWNER' AND status = 'ACTIVE'",
                Integer.class,
                f.workspace()))
        .isEqualTo(1);
  }

  @Test
  void concurrentOwnersCannotSuspendEachOtherAndLeaveNoActiveOwner() throws Exception {
    Fixture f = fixture();
    jdbc.update(
        "UPDATE identity.memberships SET role = 'ORG_OWNER' WHERE id = ?::uuid", f.membershipId());
    String ownerMembership =
        jdbc.queryForObject(
            "SELECT id::text FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid",
            String.class,
            f.owner().accountId(),
            f.workspace());
    java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
    try (java.util.concurrent.ExecutorService executor =
        java.util.concurrent.Executors.newFixedThreadPool(2)) {
      java.util.concurrent.Future<HttpResponse<String>> first =
          executor.submit(
              () -> {
                start.await();
                return change(f, "status", "SUSPENDED", "Owner A thao tác");
              });
      java.util.concurrent.Future<HttpResponse<String>> second =
          executor.submit(
              () -> {
                start.await();
                return request(
                    "PUT",
                    MEMBERS + "/" + ownerMembership + "/status",
                    "{\"status\":\"SUSPENDED\",\"reason\":\"Owner B thao tác\"}",
                    f.member().token(),
                    f.workspace());
              });
      start.countDown();
      java.util.List<Integer> statuses =
          java.util.List.of(
              first.get(30, java.util.concurrent.TimeUnit.SECONDS).statusCode(),
              second.get(30, java.util.concurrent.TimeUnit.SECONDS).statusCode());
      assertThat(statuses).containsExactlyInAnyOrder(200, 403);
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity.memberships WHERE workspace_id = ?::uuid AND role = 'ORG_OWNER' AND status = 'ACTIVE'",
                Integer.class,
                f.workspace()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.membership_changes WHERE workspace_id = ?::uuid",
                Integer.class,
                f.workspace()))
        .isEqualTo(1);
  }

  @Test
  void conflictsDoNotWriteHistoryAndManagersCannotElevateOthers() throws Exception {
    Fixture f = fixture();
    jdbc.update(
        "INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at) VALUES (?, ?::uuid, ?::uuid, 'REVIEWER', 'SUSPENDED', now())",
        UUID.randomUUID(),
        f.member().accountId(),
        f.workspace());
    assertProblem(change(f, "role", "REVIEWER", "Vai trò trùng"), 409, "MEMBER_ALREADY_EXISTS");
    assertProblem(change(f, "role", "TEACHER", "Không thay đổi"), 409, "MEMBER_STATE_CONFLICT");
    assertThat(change(f, "status", "SUSPENDED", "Tạm nghỉ").statusCode()).isEqualTo(200);
    assertProblem(change(f, "status", "SUSPENDED", "Lặp lại"), 409, "MEMBER_STATE_CONFLICT");
    assertProblem(change(f, "role", "ORG_MANAGER", "Đang đình chỉ"), 409, "MEMBER_STATE_CONFLICT");
    assertThat(change(f, "status", "ACTIVE", "Quay lại").statusCode()).isEqualTo(200);
    assertThat(change(f, "role", "ORG_MANAGER", "Quản lý").statusCode()).isEqualTo(200);
    String other = UUID.randomUUID().toString();
    jdbc.update(
        "INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at) VALUES (?::uuid, ?::uuid, ?::uuid, 'TEACHER', 'ACTIVE', now())",
        other,
        f.owner().accountId(),
        f.workspace());
    assertProblem(
        request(
            "PUT",
            MEMBERS + "/" + other + "/role",
            "{\"role\":\"ORG_MANAGER\",\"reason\":\"Vượt quyền\"}",
            f.member().token(),
            f.workspace()),
        403,
        "MEMBER_CHANGE_NOT_ALLOWED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM organization.membership_changes WHERE workspace_id = ?::uuid",
                Integer.class,
                f.workspace()))
        .isEqualTo(3);
  }

  private HttpResponse<String> change(Fixture f, String kind, String value, String reason)
      throws Exception {
    return change(f, kind, value, reason, f.owner().token());
  }

  private HttpResponse<String> change(
      Fixture f, String kind, String value, String reason, String token) throws Exception {
    return request(
        "PUT",
        MEMBERS + "/" + f.membershipId() + "/" + kind,
        "{\"" + kind + "\":\"" + value + "\",\"reason\":\"" + reason + "\"}",
        token,
        f.workspace());
  }

  private void assertProblem(HttpResponse<String> response, int status, String code)
      throws Exception {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo(code);
    assertThat(problem.path("correlationId").asString()).isNotBlank();
  }

  private Fixture fixture() throws Exception {
    String credential = "Aa1!" + UUID.randomUUID();
    String ownerEmail = "member-owner-" + UUID.randomUUID() + "@example.test";
    String memberEmail = "member-teacher-" + UUID.randomUUID() + "@example.test";
    Session initial = registerTeacher(ownerEmail, credential);
    Session member = registerTeacher(memberEmail, credential);
    HttpResponse<String> created =
        request(
            "POST",
            "/api/v1/organizations",
            profile("Trường Membership", "members-" + shortId()),
            initial.token(),
            null);
    assertThat(created.statusCode()).isEqualTo(201);
    String workspace = json.readTree(created.body()).path("data").path("id").asString();
    Session owner = login(ownerEmail, credential, workspace);
    String membership = UUID.randomUUID().toString();
    jdbc.update(
        "INSERT INTO identity.memberships (id, account_id, workspace_id, role, status, created_at) VALUES (?::uuid, ?::uuid, ?::uuid, 'TEACHER', 'ACTIVE', now())",
        membership,
        member.accountId(),
        workspace);
    HttpResponse<String> loggedIn =
        request(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + memberEmail + "\",\"password\":\"" + credential + "\"}",
            null,
            null);
    assertThat(loggedIn.statusCode()).isEqualTo(200);
    return new Fixture(owner, session(loggedIn), workspace, membership, memberEmail, credential);
  }

  private record Fixture(
      Session owner,
      Session member,
      String workspace,
      String membershipId,
      String memberEmail,
      String credential) {}

  private Session registerTeacher(String email, String credential) throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/auth/register",
            "{\"email\":\""
                + email
                + "\",\"password\":\""
                + credential
                + "\",\"intent\":\"TEACHING\"}",
            null,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    return session(response);
  }

  private Session login(String email, String credential, String expectedWorkspace)
      throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/auth/login",
            "{\"email\":\"" + email + "\",\"password\":\"" + credential + "\"}",
            null,
            null);
    Session result = session(response);
    assertThat(response.body()).contains(expectedWorkspace, "ORGANIZATION_MANAGE");
    return result;
  }

  private Session session(HttpResponse<String> response) throws Exception {
    JsonNode data = json.readTree(response.body()).path("data");
    return new Session(
        data.path("accessToken").asString(), data.path("user").path("id").asString());
  }

  private HttpResponse<String> request(
      String method, String path, String body, String token, String tenantId) throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString());
    if (token != null) builder.header("Authorization", "Bearer " + token);
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId);
    builder.method(
        method,
        body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private String profile(String name, String slug) {
    return """
        {"name":"%s","slug":"%s","description":"Đào tạo chất lượng cao",\
        "contactEmail":"contact@example.test","phone":"+84 901 234 567",\
        "website":"https://example.test","address":"Hà Nội"}
        """
        .formatted(name, slug);
  }

  private String shortId() {
    return UUID.randomUUID().toString().substring(0, 8);
  }

  private record Session(String token, String accountId) {}
}
