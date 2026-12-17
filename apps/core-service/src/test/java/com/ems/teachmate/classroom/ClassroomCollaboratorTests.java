package com.ems.teachmate.classroom;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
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
class ClassroomCollaboratorTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  private UUID invite(Account owner, Account teacher, UUID cls, String role) throws Exception {
    HttpResponse<String> response =
        post(
            "/api/v1/classrooms/" + cls + "/collaborators",
            "{\"email\":\"" + teacher.email() + "\",\"role\":\"" + role + "\"}",
            owner,
            owner.workspaceId());
    assertMatches("inviteClassroomCollaborator", 201, response);
    return UUID.fromString(json.readTree(response.body()).path("data").path("id").asString());
  }

  private HttpResponse<String> change(
      String method, String path, String body, Account actor, UUID ws) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + actor.token())
            .header("X-Tenant-Id", ws.toString())
            .header("Content-Type", "application/json")
            .method(method, HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void rolesAreClassScopedAndRevocationAndSuspensionUseTheSameToken() throws Exception {
    Account owner = register("TEACHING");
    Account co = register("TEACHING");
    addMembership(co.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    co = login(co);
    UUID a = createClassroom(owner, "Lớp A"), b = createClassroom(owner, "Lớp B");
    assertProblem(
        get("/api/v1/classrooms/" + a, co, owner.workspaceId()), 404, "CLASSROOM_NOT_FOUND");
    UUID id = invite(owner, co, a, "CO_TEACHER");
    assertMatches(
        "listMyCollaborationInvitations",
        200,
        get("/api/v1/classrooms/collaboration-invitations", co, owner.workspaceId()));
    assertMatches(
        "acceptCollaborationInvitation",
        200,
        post(
            "/api/v1/classrooms/collaboration-invitations/" + id + "/accept",
            "{}",
            co,
            owner.workspaceId()));
    assertThat(
            post(
                    "/api/v1/classrooms/collaboration-invitations/" + id + "/accept",
                    "{}",
                    co,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            change(
                    "PATCH",
                    "/api/v1/classrooms/" + a,
                    "{\"name\":\"Lớp A mới\",\"subject\":\"Toán\"}",
                    co,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertProblem(
        get("/api/v1/classrooms/" + b, co, owner.workspaceId()), 404, "CLASSROOM_NOT_FOUND");
    assertThat(get("/api/v1/classrooms", co, owner.workspaceId()).body())
        .contains(a.toString())
        .doesNotContain(b.toString());
    assertProblem(
        post("/api/v1/classrooms/" + a + "/clone", "{}", co, owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    assertMatches(
        "revokeClassroomCollaborator",
        200,
        post(
            "/api/v1/classrooms/" + a + "/collaborators/" + id + "/revoke",
            "{}",
            owner,
            owner.workspaceId()));
    assertThat(
            post(
                    "/api/v1/classrooms/" + a + "/collaborators/" + id + "/revoke",
                    "{}",
                    owner,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertProblem(
        get("/api/v1/classrooms/" + a, co, owner.workspaceId()), 404, "CLASSROOM_NOT_FOUND");
    assertProblem(
        post(
            "/api/v1/classrooms/collaboration-invitations/" + id + "/accept",
            "{}",
            co,
            owner.workspaceId()),
        409,
        "CLASSROOM_COLLABORATION_NOT_PENDING");
    UUID next = invite(owner, co, a, "ASSISTANT");
    assertThat(
            post(
                    "/api/v1/classrooms/collaboration-invitations/" + next + "/accept",
                    "{}",
                    co,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(get("/api/v1/classrooms/" + a, co, owner.workspaceId()).body())
        .contains("ASSISTANT");
    assertProblem(
        change(
            "PATCH",
            "/api/v1/classrooms/" + a,
            "{\"name\":\"X\",\"subject\":\"Toán\"}",
            co,
            owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    assertProblem(
        post(
            "/api/v1/classrooms/" + a + "/collaborators",
            "{\"email\":\"teacher@example.test\",\"role\":\"CO_TEACHER\"}",
            co,
            owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    assertProblem(
        post(
            "/api/v1/classrooms/" + a + "/collaborators/" + next + "/revoke",
            "{}",
            co,
            owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    assertProblem(
        post("/api/v1/classrooms/" + a + "/archive", "{}", co, owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    assertProblem(
        post("/api/v1/classrooms/" + a + "/clone", "{}", co, owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    assertMatches(
        "listClassroomCollaborators",
        200,
        get("/api/v1/classrooms/" + a + "/collaborators", co, owner.workspaceId()));
    jdbc.update(
        "update identity.memberships set status='SUSPENDED' where account_id=? and workspace_id=?",
        co.accountId(),
        owner.workspaceId());
    assertThat(get("/api/v1/classrooms/" + a, co, owner.workspaceId()).statusCode()).isEqualTo(403);
  }

  @Test
  void businessErrorsOwnershipExpiryArchiveAndMigrationConstraints() throws Exception {
    Account owner = register("TEACHING"), co = register("TEACHING"), other = register("TEACHING");
    addMembership(co.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    co = login(co);
    addMembership(other.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    other = login(other);
    UUID cls = createClassroom(owner, "Lớp kiểm tra"), b = createClassroom(owner, "Lớp khác");
    assertProblem(
        post(
            "/api/v1/classrooms/" + cls + "/collaborators",
            "{\"email\":\"unknown@example.test\",\"role\":\"ASSISTANT\"}",
            owner,
            owner.workspaceId()),
        422,
        "CLASSROOM_COLLABORATOR_NOT_ELIGIBLE");
    assertProblem(
        post(
            "/api/v1/classrooms/" + cls + "/collaborators",
            "{\"email\":\"" + owner.email() + "\",\"role\":\"ASSISTANT\"}",
            owner,
            owner.workspaceId()),
        422,
        "CLASSROOM_COLLABORATOR_INVALID_TARGET");
    assertProblem(
        post(
            "/api/v1/classrooms/" + cls + "/collaborators",
            "{\"email\":\"" + co.email() + "\",\"role\":\"OWNER\"}",
            owner,
            owner.workspaceId()),
        422,
        "VALIDATION_ERROR");
    UUID id = invite(owner, co, cls, "ASSISTANT");
    assertProblem(
        post(
            "/api/v1/classrooms/collaboration-invitations/" + id + "/accept",
            "{}",
            other,
            owner.workspaceId()),
        404,
        "CLASSROOM_COLLABORATOR_NOT_FOUND");
    assertProblem(
        post(
            "/api/v1/classrooms/" + b + "/collaborators/" + id + "/revoke",
            "{}",
            owner,
            owner.workspaceId()),
        404,
        "CLASSROOM_COLLABORATOR_NOT_FOUND");
    assertProblem(
        post(
            "/api/v1/classrooms/" + cls + "/collaborators",
            "{\"email\":\"" + co.email() + "\",\"role\":\"CO_TEACHER\"}",
            owner,
            owner.workspaceId()),
        409,
        "CLASSROOM_COLLABORATOR_EXISTS");
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                jdbc.update(
                    "insert into classroom.collaborators select ?,workspace_id,classroom_id,account_id,role,status,invited_by,invited_at,expires_at,responded_at,revoked_at,revoked_by from classroom.collaborators where id=?",
                    UUID.randomUUID(),
                    id))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    jdbc.update(
        "update classroom.collaborators set invited_at=now()-interval '169 hours',expires_at=now()-interval '1 hour' where id=?",
        id);
    assertProblem(
        post(
            "/api/v1/classrooms/collaboration-invitations/" + id + "/accept",
            "{}",
            co,
            owner.workspaceId()),
        409,
        "CLASSROOM_COLLABORATION_EXPIRED");
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () ->
                jdbc.update(
                    "update classroom.collaborators set expires_at=invited_at+interval '167 hours' where id=?",
                    id))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> jdbc.update("update classroom.collaborators set role='OWNER' where id=?", id))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> jdbc.update("update classroom.collaborators set status='REVOKED' where id=?", id))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    UUID fresh = invite(owner, co, cls, "CO_TEACHER");
    assertThat(
            post("/api/v1/classrooms/" + cls + "/archive", "{}", owner, owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertProblem(
        post(
            "/api/v1/classrooms/collaboration-invitations/" + fresh + "/accept",
            "{}",
            co,
            owner.workspaceId()),
        409,
        "CLASSROOM_ARCHIVED");
    assertProblem(
        post(
            "/api/v1/classrooms/" + cls + "/collaborators",
            "{\"email\":\"" + other.email() + "\",\"role\":\"ASSISTANT\"}",
            owner,
            owner.workspaceId()),
        409,
        "CLASSROOM_ARCHIVED");
  }

  @Test
  void coTeacherManagesStudentsWhileAssistantReadsOnlyAndAdministratorsKeepVisibility()
      throws Exception {
    Account owner = register("TEACHING"),
        member = register("TEACHING"),
        student = register("LEARNING");
    addMembership(member.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    member = login(member);
    UUID cls = createClassroom(owner, "Lớp ma trận quyền");
    String path = "/api/v1/classrooms/" + cls;
    String code =
        json.readTree(get(path, owner, owner.workspaceId()).body())
            .path("data")
            .path("joinCode")
            .asString();
    HttpResponse<String> joined =
        post(
            "/api/v1/classrooms/join",
            "{\"code\":\"" + code + "\",\"classroomId\":\"" + cls + "\"}",
            student,
            student.workspaceId());
    assertThat(joined.statusCode()).isIn(200, 201);
    UUID enrollment =
        UUID.fromString(json.readTree(joined.body()).path("data").path("id").asString());
    UUID grant = invite(owner, member, cls, "CO_TEACHER");
    assertThat(
            post(
                    "/api/v1/classrooms/collaboration-invitations/" + grant + "/accept",
                    "{}",
                    member,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            change("PUT", path + "/join-settings", "{\"capacity\":20}", member, owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(post(path + "/join-code/rotate", "{}", member, owner.workspaceId()).statusCode())
        .isEqualTo(200);
    assertThat(
            post(path + "/enrollments/" + enrollment + "/remove", "{}", member, owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            post(
                    path + "/enrollments/" + enrollment + "/restore",
                    "{}",
                    member,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            post(
                    path + "/roster-imports",
                    "{\"rows\":[{\"rowNumber\":1,\"email\":\"" + student.email() + "\"}]}",
                    member,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(
            post(path + "/collaborators/" + grant + "/revoke", "{}", owner, owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    UUID assistant = invite(owner, member, cls, "ASSISTANT");
    assertThat(
            post(
                    "/api/v1/classrooms/collaboration-invitations/" + assistant + "/accept",
                    "{}",
                    member,
                    owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
    for (String suffix : java.util.List.of("", "/enrollments", "/join-settings", "/collaborators"))
      assertThat(get(path + suffix, member, owner.workspaceId()).statusCode()).isEqualTo(200);
    overridePermission(
        member.accountId(), owner.workspaceId(), "CLASSROOM_ROSTER_EMAIL_READ", "GRANT");
    assertThat(
            json.readTree(get(path + "/enrollments", member, owner.workspaceId()).body())
                .path("data")
                .path("items")
                .get(0)
                .path("studentEmail")
                .isNull())
        .isTrue();
    assertProblem(
        change("PUT", path + "/join-settings", "{\"capacity\":20}", member, owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    for (String suffix :
        java.util.List.of(
            "/join-code/rotate",
            "/enrollments/" + enrollment + "/remove",
            "/enrollments/" + enrollment + "/restore"))
      assertProblem(
          post(path + suffix, "{}", member, owner.workspaceId()), 403, "CLASSROOM_ACCESS_DENIED");
    assertProblem(
        post(
            path + "/roster-imports",
            "{\"rows\":[{\"rowNumber\":1,\"email\":\"student@example.test\"}]}",
            member,
            owner.workspaceId()),
        403,
        "CLASSROOM_ACCESS_DENIED");
    assertProblem(get(path, member, UUID.randomUUID()), 403, "CROSS_TENANT_ACCESS_DENIED");
    UUID other = createClassroom(owner, "Lớp chỉ quản trị viên thấy");
    for (String role : java.util.List.of("ORG_MANAGER", "ORG_OWNER")) {
      jdbc.update(
          "update identity.memberships set role=? where account_id=? and workspace_id=?",
          role,
          member.accountId(),
          owner.workspaceId());
      assertThat(get("/api/v1/classrooms", member, owner.workspaceId()).body())
          .contains(other.toString());
      assertThat(get("/api/v1/classrooms/" + other, member, owner.workspaceId()).statusCode())
          .isEqualTo(200);
    }
  }

  @Test
  void concurrentAcceptAndRevokeNeverResurrectsTheGrant() throws Exception {
    Account owner = register("TEACHING"), initial = register("TEACHING");
    addMembership(initial.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    Account member = login(initial);
    UUID cls = createClassroom(owner, "Lớp khóa"), grant = invite(owner, member, cls, "CO_TEACHER");
    java.util.concurrent.ExecutorService pool =
        java.util.concurrent.Executors.newFixedThreadPool(2);
    java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
    try {
      java.util.concurrent.Future<HttpResponse<String>> accepted =
          pool.submit(
              () -> {
                start.await();
                return post(
                    "/api/v1/classrooms/collaboration-invitations/" + grant + "/accept",
                    "{}",
                    member,
                    owner.workspaceId());
              });
      java.util.concurrent.Future<HttpResponse<String>> revoked =
          pool.submit(
              () -> {
                start.await();
                return post(
                    "/api/v1/classrooms/" + cls + "/collaborators/" + grant + "/revoke",
                    "{}",
                    owner,
                    owner.workspaceId());
              });
      start.countDown();
      assertThat(accepted.get(15, java.util.concurrent.TimeUnit.SECONDS).statusCode())
          .isIn(200, 409);
      assertThat(revoked.get(15, java.util.concurrent.TimeUnit.SECONDS).statusCode())
          .isEqualTo(200);
      assertProblem(
          get("/api/v1/classrooms/" + cls, member, owner.workspaceId()),
          404,
          "CLASSROOM_NOT_FOUND");
      assertThat(
              jdbc.queryForObject(
                  "select status from classroom.collaborators where id=?", String.class, grant))
          .isEqualTo("REVOKED");
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void ineligibleTargetsReturnIdenticalProblemsAndDeclineIsAccountAndTenantScoped()
      throws Exception {
    Account owner = register("TEACHING"),
        member = register("TEACHING"),
        nonMember = register("TEACHING"),
        student = register("LEARNING"),
        admin = register("TEACHING");
    addMembership(member.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    member = login(member);
    addMembership(student.accountId(), owner.workspaceId(), "STUDENT", "ACTIVE");
    addMembership(admin.accountId(), owner.workspaceId(), "ORG_MANAGER", "ACTIVE");
    UUID cls = createClassroom(owner, "Lớp phản hồi lời mời");
    String path = "/api/v1/classrooms/" + cls + "/collaborators";
    tools.jackson.databind.node.ObjectNode expected = null;
    for (String email :
        java.util.List.of(
            "unknown-" + UUID.randomUUID() + "@example.test",
            nonMember.email(),
            student.email(),
            admin.email())) {
      HttpResponse<String> response =
          post(
              path,
              "{\"email\":\"" + email + "\",\"role\":\"ASSISTANT\"}",
              owner,
              owner.workspaceId());
      assertProblem(response, 422, "CLASSROOM_COLLABORATOR_NOT_ELIGIBLE");
      tools.jackson.databind.node.ObjectNode body =
          (tools.jackson.databind.node.ObjectNode) json.readTree(response.body());
      body.remove("correlationId");
      body.remove("instance");
      if (expected == null) expected = body;
      else assertThat(body).isEqualTo(expected);
    }
    assertProblem(get(path, member, UUID.randomUUID()), 403, "CROSS_TENANT_ACCESS_DENIED");
    UUID id = invite(owner, member, cls, "ASSISTANT");
    String decline = "/api/v1/classrooms/collaboration-invitations/" + id + "/decline";
    assertProblem(
        post(decline, "{}", owner, owner.workspaceId()), 404, "CLASSROOM_COLLABORATOR_NOT_FOUND");
    HttpResponse<String> response = post(decline, "{}", member, owner.workspaceId());
    assertMatches("declineCollaborationInvitation", 200, response);
    assertThat(json.readTree(response.body()).path("data").path("status").asString())
        .isEqualTo("DECLINED");
    assertProblem(
        post(decline, "{}", member, owner.workspaceId()),
        409,
        "CLASSROOM_COLLABORATION_NOT_PENDING");
    assertProblem(
        get("/api/v1/classrooms/" + cls, member, owner.workspaceId()), 404, "CLASSROOM_NOT_FOUND");
    assertThat(
            get("/api/v1/classrooms/collaboration-invitations", member, owner.workspaceId()).body())
        .doesNotContain(id.toString());
    assertThat(invite(owner, member, cls, "CO_TEACHER")).isNotEqualTo(id);
  }

  private Account register(String intent) throws Exception {
    UUID marker = UUID.randomUUID();
    String email = "security-" + marker + "@example.test";
    String password = marker.toString();
    HttpResponse<String> response =
        TestAccounts.registerVerified(client, port, accountMail, email, password, intent);
    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode data = json.readTree(response.body()).path("data");
    return new Account(
        UUID.fromString(data.path("user").path("id").asString()),
        email,
        password,
        data.path("accessToken").asString(),
        UUID.fromString(
            data.path("user").path("memberships").get(0).path("workspaceId").asString()));
  }

  private Account login(Account account) throws Exception {
    HttpResponse<String> response =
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
    HttpResponse<String> response =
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
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + account.token())
            .GET();
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId.toString());
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String path, String body, Account account, UUID tenantId)
      throws Exception {
    Builder builder =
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
