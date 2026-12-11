package com.ems.teachmate.security;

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
class TenantSecurityRegressionTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;
  @Autowired com.ems.teachmate.guardian.application.port.in.GuardianAccessUseCase guardianAccess;

  @Test
  void linkedParentAccessIsRevokedImmediately() throws Exception {
    Account student = register("LEARNING");
    Account parent = register("PARENTING");
    UUID invitation = UUID.randomUUID();
    UUID link = UUID.randomUUID();
    jdbc.update(
        "insert into guardian.link_invitations(id,student_account_id,parent_email,initiator_type,initiated_by,source_workspace_id,token_hash,code_hash,status,expires_at,created_at,accepted_at,accepted_by) values (?,?,?,'STUDENT',?,?,?,?,'ACCEPTED',now()+interval '7 days',now(),now(),?)",
        invitation,
        student.accountId(),
        parent.email(),
        student.accountId(),
        student.workspaceId(),
        UUID.randomUUID().toString().replace("-", "").repeat(2),
        UUID.randomUUID().toString().replace("-", "").repeat(2),
        parent.accountId());
    jdbc.update(
        "insert into guardian.links(id,parent_account_id,student_account_id,invitation_id,status,linked_at) values (?,?,?,?,'ACTIVE',now())",
        link,
        parent.accountId(),
        student.accountId(),
        invitation);
    com.ems.teachmate.tenancy.domain.TenantContext context =
        new com.ems.teachmate.tenancy.domain.TenantContext(
            parent.workspaceId(), parent.accountId(), "guardian-revocation-test");
    assertThat(guardianAccess.canReadStudent(context, student.accountId())).isTrue();
    assertThat(
            post("/api/v1/guardian-links/" + link + "/revoke", "{}", parent, parent.workspaceId())
                .statusCode())
        .isEqualTo(200);
    assertThat(guardianAccess.canReadStudent(context, student.accountId())).isFalse();
    assertProblem(
        get("/api/v1/guardian-links/children/" + student.accountId(), parent, parent.workspaceId()),
        404,
        "GUARDIAN_LINK_NOT_FOUND");
  }

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void coTeacherCanUseSharedWorkspaceButCannotUseItToReadAnotherTenant() throws Exception {
    Account owner = register("TEACHING");
    Account coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    coTeacher = login(coTeacher);
    UUID classroomId = createClassroom(owner, "Lớp chia sẻ an toàn");

    UUID grant = UUID.randomUUID();
    jdbc.update(
        "insert into classroom.collaborators(id,workspace_id,classroom_id,account_id,role,status,invited_by,invited_at,expires_at,responded_at) values (?,?,?,?,'CO_TEACHER','ACTIVE',?,now(),now()+interval '168 hours',now())",
        grant,
        owner.workspaceId(),
        classroomId,
        coTeacher.accountId(),
        owner.accountId());
    HttpResponse<String> shared =
        get("/api/v1/classrooms/" + classroomId, coTeacher, owner.workspaceId());
    assertThat(shared.statusCode()).isEqualTo(200);
    assertThat(shared.body()).contains("Lớp chia sẻ an toàn", owner.workspaceId().toString());

    HttpResponse<String> idor =
        get("/api/v1/classrooms/" + classroomId, coTeacher, coTeacher.workspaceId());
    assertThat(idor.statusCode()).isEqualTo(404);
    assertThat(idor.body()).doesNotContain("Lớp chia sẻ an toàn", owner.workspaceId().toString());

    assertProblem(
        get("/api/v1/classrooms", owner, coTeacher.workspaceId()),
        403,
        "CROSS_TENANT_ACCESS_DENIED");
  }

  @Test
  void unassignedTeacherMemberCannotReadClassInSharedWorkspace() throws Exception {
    Account owner = register("TEACHING"), teacher = register("TEACHING");
    addMembership(teacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    teacher = login(teacher);
    UUID cls = createClassroom(owner, "Lớp riêng tư");
    HttpResponse<String> response = get("/api/v1/classrooms/" + cls, teacher, owner.workspaceId());
    assertProblem(response, 404, "CLASSROOM_NOT_FOUND");
    assertThat(response.body()).doesNotContain("Lớp riêng tư", owner.workspaceId().toString());
    assertThat(get("/api/v1/classrooms", teacher, owner.workspaceId()).body())
        .doesNotContain(cls.toString());
  }

  @Test
  void tenantHeaderCannotBeMissingMalformedOrForged() throws Exception {
    Account teacher = register("TEACHING");

    assertProblem(get("/api/v1/classrooms", teacher, null), 400, "TENANT_CONTEXT_REQUIRED");
    assertProblem(get("/api/v1/classrooms", teacher, "not-a-uuid"), 400, "TENANT_CONTEXT_REQUIRED");
    assertProblem(
        get("/api/v1/classrooms", teacher, UUID.randomUUID()), 403, "CROSS_TENANT_ACCESS_DENIED");
  }

  @Test
  void unlinkedParentCannotReadClassroomEvenWhenAnActionPermissionIsGranted() throws Exception {
    Account teacher = register("TEACHING");
    Account parent = register("PARENTING");
    addMembership(parent.accountId(), teacher.workspaceId(), "PARENT", "ACTIVE");
    parent = login(parent);
    UUID classroomId = createClassroom(teacher, "Lớp dữ liệu trẻ em");

    assertProblem(
        get("/api/v1/classrooms/" + classroomId, parent, teacher.workspaceId()),
        403,
        "ACCESS_DENIED");

    overridePermission(parent.accountId(), teacher.workspaceId(), "CLASSROOM_READ", "GRANT");
    parent = login(parent);
    HttpResponse<String> relationshipBoundary =
        get("/api/v1/classrooms/" + classroomId, parent, teacher.workspaceId());
    assertProblem(relationshipBoundary, 403, "TEACHER_WORKSPACE_ACCESS_DENIED");
    assertThat(relationshipBoundary.body()).doesNotContain("Lớp dữ liệu trẻ em");
  }

  @Test
  void workspaceDenyCannotBeBypassedByPermissionFromAnotherWorkspace() throws Exception {
    Account owner = register("TEACHING");
    Account coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    overridePermission(coTeacher.accountId(), owner.workspaceId(), "CLASSROOM_READ", "DENY");
    coTeacher = login(coTeacher);

    assertProblem(get("/api/v1/classrooms", coTeacher, owner.workspaceId()), 403, "ACCESS_DENIED");
    assertThat(get("/api/v1/classrooms", coTeacher, coTeacher.workspaceId()).statusCode())
        .isEqualTo(200);
  }

  @Test
  void suspendedCoTeacherIsRejectedEvenWithAnAccessTokenIssuedBeforeSuspension() throws Exception {
    Account owner = register("TEACHING");
    Account coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    coTeacher = login(coTeacher);

    jdbc.update(
        """
        UPDATE identity.memberships SET status = 'SUSPENDED'
        WHERE account_id = ? AND workspace_id = ? AND role = 'TEACHER'
        """,
        coTeacher.accountId(),
        owner.workspaceId());

    assertProblem(get("/api/v1/classrooms", coTeacher, owner.workspaceId()), 403, "ACCESS_DENIED");
  }

  @Test
  void nonAdministratorRolesCannotReachRbacAdministration() throws Exception {
    Account teacher = register("TEACHING");
    Account student = register("LEARNING");
    Account parent = register("PARENTING");

    assertProblem(get("/api/v1/rbac/permissions", teacher, null), 403, "ACCESS_DENIED");
    assertProblem(get("/api/v1/rbac/permissions", student, null), 403, "ACCESS_DENIED");
    assertProblem(get("/api/v1/rbac/permissions", parent, null), 403, "ACCESS_DENIED");
    assertProblem(get("/api/v1/rbac/audit-events", teacher, null), 403, "ACCESS_DENIED");
    assertProblem(get("/api/v1/rbac/audit-events", student, null), 403, "ACCESS_DENIED");
    assertProblem(get("/api/v1/rbac/audit-events", parent, null), 403, "ACCESS_DENIED");
  }

  @Test
  void sqlPromotionTakesEffectWithoutReissuingTheToken() throws Exception {
    Account owner = register("TEACHING");
    Account coTeacher = register("TEACHING");
    addMembership(coTeacher.accountId(), owner.workspaceId(), "TEACHER", "ACTIVE");
    coTeacher = login(coTeacher);
    assertProblem(
        get("/api/v1/organizations/current/invitations", coTeacher, owner.workspaceId()),
        403,
        "ACCESS_DENIED");
    jdbc.update(
        "UPDATE identity.memberships SET role = 'ORG_MANAGER' WHERE account_id = ? AND workspace_id = ?",
        coTeacher.accountId(),
        owner.workspaceId());
    assertThat(
            get("/api/v1/organizations/current/invitations", coTeacher, owner.workspaceId())
                .statusCode())
        .isEqualTo(200);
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
