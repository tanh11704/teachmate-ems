package com.ems.teachmate.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TenantSecurityRegressionTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void coTeacherCanUseSharedWorkspaceButCannotUseItToReadAnotherTenant() throws Exception {
    var owner = register("TEACHING");
    var coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    coTeacher = login(coTeacher);
    var classroomId = createClassroom(owner, "Lớp chia sẻ an toàn");

    var shared = get("/api/v1/classrooms/" + classroomId, coTeacher, owner.workspaceId());
    assertThat(shared.statusCode()).isEqualTo(200);
    assertThat(shared.body()).contains("Lớp chia sẻ an toàn", owner.workspaceId().toString());

    var idor = get("/api/v1/classrooms/" + classroomId, coTeacher, coTeacher.workspaceId());
    assertThat(idor.statusCode()).isEqualTo(404);
    assertThat(idor.body()).doesNotContain("Lớp chia sẻ an toàn", owner.workspaceId().toString());

    assertProblem(
        get("/api/v1/classrooms", owner, coTeacher.workspaceId()),
        403,
        "CROSS_TENANT_ACCESS_DENIED");
  }

  @Test
  void tenantHeaderCannotBeMissingMalformedOrForged() throws Exception {
    var teacher = register("TEACHING");

    assertProblem(get("/api/v1/classrooms", teacher, null), 400, "TENANT_CONTEXT_REQUIRED");
    assertProblem(get("/api/v1/classrooms", teacher, "not-a-uuid"), 400, "TENANT_CONTEXT_REQUIRED");
    assertProblem(
        get("/api/v1/classrooms", teacher, UUID.randomUUID()), 403, "CROSS_TENANT_ACCESS_DENIED");
  }

  @Test
  void unlinkedParentCannotReadClassroomEvenWhenAnActionPermissionIsGranted() throws Exception {
    var teacher = register("TEACHING");
    var parent = register("PARENTING");
    addMembership(parent.accountId(), teacher.workspaceId(), "PARENT", "ACTIVE");
    parent = login(parent);
    var classroomId = createClassroom(teacher, "Lớp dữ liệu trẻ em");

    assertProblem(
        get("/api/v1/classrooms/" + classroomId, parent, teacher.workspaceId()),
        403,
        "ACCESS_DENIED");

    overridePermission(parent.accountId(), teacher.workspaceId(), "CLASSROOM_READ", "GRANT");
    parent = login(parent);
    var relationshipBoundary =
        get("/api/v1/classrooms/" + classroomId, parent, teacher.workspaceId());
    assertProblem(relationshipBoundary, 403, "TEACHER_WORKSPACE_ACCESS_DENIED");
    assertThat(relationshipBoundary.body()).doesNotContain("Lớp dữ liệu trẻ em");
  }

  @Test
  void workspaceDenyCannotBeBypassedByPermissionFromAnotherWorkspace() throws Exception {
    var owner = register("TEACHING");
    var coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    overridePermission(coTeacher.accountId(), owner.workspaceId(), "CLASSROOM_READ", "DENY");
    coTeacher = login(coTeacher);

    assertProblem(get("/api/v1/classrooms", coTeacher, owner.workspaceId()), 403, "ACCESS_DENIED");
    assertThat(get("/api/v1/classrooms", coTeacher, coTeacher.workspaceId()).statusCode())
        .isEqualTo(200);
  }

  @Test
  void suspendedCoTeacherIsRejectedEvenWithAnAccessTokenIssuedBeforeSuspension() throws Exception {
    var owner = register("TEACHING");
    var coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    coTeacher = login(coTeacher);

    jdbc.update(
        """
        UPDATE identity.memberships SET status = 'SUSPENDED'
        WHERE account_id = ? AND workspace_id = ? AND role = 'TEACHER'
        """,
        coTeacher.accountId(),
        owner.workspaceId());

    assertProblem(
        get("/api/v1/classrooms", coTeacher, owner.workspaceId()),
        403,
        "TEACHER_WORKSPACE_ACCESS_DENIED");
  }

  @Test
  void nonAdministratorRolesCannotReachRbacAdministration() throws Exception {
    var teacher = register("TEACHING");
    var student = register("LEARNING");
    var parent = register("PARENTING");

    assertProblem(get("/api/v1/rbac/permissions", teacher, null), 403, "ACCESS_DENIED");
    assertProblem(get("/api/v1/rbac/permissions", student, null), 403, "ACCESS_DENIED");
    assertProblem(get("/api/v1/rbac/permissions", parent, null), 403, "ACCESS_DENIED");
  }

  private Account register(String intent) throws Exception {
    var marker = UUID.randomUUID();
    var email = "security-" + marker + "@example.test";
    var password = marker.toString();
    var response =
        post(
            "/api/v1/auth/register",
            "{\"email\":\""
                + email
                + "\",\"password\":\""
                + password
                + "\",\"intent\":\""
                + intent
                + "\"}",
            null,
            null);
    assertThat(response.statusCode()).isEqualTo(201);
    var data = json.readTree(response.body()).path("data");
    return new Account(
        UUID.fromString(data.path("user").path("id").asString()),
        email,
        password,
        data.path("accessToken").asString(),
        UUID.fromString(
            data.path("user").path("memberships").get(0).path("workspaceId").asString()));
  }

  private Account login(Account account) throws Exception {
    var response =
        post(
            "/api/v1/auth/login",
            "{\"email\":\"" + account.email() + "\",\"password\":\"" + account.password() + "\"}",
            null,
            null);
    assertThat(response.statusCode()).isEqualTo(200);
    return account.withToken(
        json.readTree(response.body()).path("data").path("accessToken").asString());
  }

  private UUID createClassroom(Account teacher, String name) throws Exception {
    var response =
        post(
            "/api/v1/classrooms",
            "{\"name\":\"" + name + "\",\"subject\":\"Bảo mật\"}",
            teacher,
            teacher.workspaceId());
    assertThat(response.statusCode()).isEqualTo(201);
    return UUID.fromString(json.readTree(response.body()).path("data").path("id").asString());
  }

  private void addMembership(UUID accountId, UUID workspaceId, String role, String status) {
    jdbc.update(
        """
        INSERT INTO identity.memberships
          (id, account_id, workspace_id, role, status, created_at)
        VALUES (?, ?, ?, ?, ?, now())
        """,
        UUID.randomUUID(),
        accountId,
        workspaceId,
        role,
        status);
  }

  private void overridePermission(
      UUID accountId, UUID workspaceId, String permission, String effect) {
    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides
          (account_id, workspace_id, permission_code, effect, created_at)
        VALUES (?, ?, ?, ?, now())
        ON CONFLICT (account_id, workspace_id, permission_code)
        DO UPDATE SET effect = EXCLUDED.effect
        """,
        accountId,
        workspaceId,
        permission,
        effect);
  }

  private void assertProblem(HttpResponse<String> response, int status, String code)
      throws Exception {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
  }

  private HttpResponse<String> get(String path, Account account, Object tenantId) throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + account.token())
            .GET();
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId.toString());
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String path, String body, Account account, UUID tenantId)
      throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (account != null) builder.header("Authorization", "Bearer " + account.token());
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId.toString());
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private record Account(
      UUID accountId, String email, String password, String token, UUID workspaceId) {
    Account withToken(String nextToken) {
      return new Account(accountId, email, password, nextToken, workspaceId);
    }
  }
}
