package com.ems.teachmate.classroom;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.classroom.application.port.in.StudentGroupRecipientQuery;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
class StudentGroupTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  private final HttpClient client = HttpClient.newHttpClient();

  @Autowired StudentGroupRecipientQuery recipients;

  @Test
  void groupLifecycleHistoryConcurrencyAndEnrollmentRestore() throws Exception {
    Session teacher = session(registerTeacher("group-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    JsonNode classroom = classroom(teacher);
    UUID classId = UUID.fromString(classroom.path("id").asString());
    String path = path(classroom);
    HttpResponse<String> created =
        post(path + "/groups", "{\"name\":\" Nhóm 1 \"}", teacher.token(), teacher.tenantId());
    assertMatches("createStudentGroup", 201, created);
    String groupId = data(created).path("id").asString();
    String groupPath = path + "/groups/" + groupId;
    UUID gid = UUID.fromString(groupId);
    assertThat(data(get(groupPath, teacher.token(), teacher.tenantId())).path("members").size())
        .isZero();
    assertThat(recipients.currentRecipientStudentIds(context(teacher), classId, gid)).isEmpty();
    HttpResponse<String> listed = get(path + "/groups", teacher.token(), teacher.tenantId());
    assertMatches("listStudentGroups", 200, listed);
    assertThat(data(listed).get(0).path("name").asString()).isEqualTo("Nhóm 1");
    HttpResponse<String> renamedResponse =
        patch(groupPath, "{\"name\":\"Nhóm mới\"}", teacher.token(), teacher.tenantId());
    assertMatches("renameStudentGroup", 200, renamedResponse);
    JsonNode renamed = data(renamedResponse);
    assertThat(renamed.path("id").asString()).isEqualTo(groupId);
    assertThat(
            data(get(path + "/groups", teacher.token(), teacher.tenantId()))
                .get(0)
                .path("name")
                .asString())
        .isEqualTo("Nhóm mới");
    assertThat(
            post(
                    path + "/groups",
                    json.writeValueAsString(
                        Map.of(
                            "name",
                            java.text.Normalizer.normalize(
                                "nhóm mới", java.text.Normalizer.Form.NFD))),
                    teacher.token(),
                    teacher.tenantId())
                .statusCode())
        .isEqualTo(409);
    JsonNode enrollment = join(student, classroom);
    String eid = enrollment.path("id").asString();
    UUID sid = UUID.fromString(enrollment.path("studentId").asString());
    String body = json.writeValueAsString(Map.of("enrollmentIds", List.of(eid, eid)));
    java.util.function.Supplier<HttpResponse<String>> adding =
        () -> {
          try {
            return post(groupPath + "/members", body, teacher.token(), teacher.tenantId());
          } catch (Exception exception) {
            throw new java.util.concurrent.CompletionException(exception);
          }
        };
    CompletableFuture<HttpResponse<String>> first = CompletableFuture.supplyAsync(adding);
    CompletableFuture<HttpResponse<String>> second = CompletableFuture.supplyAsync(adding);
    assertMatches("addStudentGroupMembers", 200, first.get());
    assertThat(second.get().statusCode()).isEqualTo(200);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from classroom.student_group_members where group_id=?::uuid and removed_at is null",
                Integer.class,
                groupId))
        .isEqualTo(1);
    String otherId =
        data(post(path + "/groups", "{\"name\":\"Nhóm B\"}", teacher.token(), teacher.tenantId()))
            .path("id")
            .asString();
    data(post(path + "/groups/" + otherId + "/members", body, teacher.token(), teacher.tenantId()));
    assertThat(recipients.currentRecipientStudentIds(context(teacher), classId, gid))
        .containsExactly(sid);
    Instant before =
        jdbc.queryForObject(
                "select added_at from classroom.student_group_members where group_id=?::uuid",
                java.sql.Timestamp.class,
                groupId)
            .toInstant();
    assertMatches("removeStudentGroupMember", 204, delete(groupPath + "/members/" + eid, teacher));
    assertThat(delete(groupPath + "/members/" + eid, teacher).statusCode()).isEqualTo(204);
    assertThat(
            jdbc.queryForObject(
                "select removed_at is not null from classroom.student_group_members where group_id=?::uuid",
                Boolean.class,
                groupId))
        .isTrue();
    assertThat(recipients.memberStudentIdsAt(context(teacher), classId, gid, before))
        .containsExactly(sid);
    data(post(groupPath + "/members", body, teacher.token(), teacher.tenantId()));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from classroom.student_group_members where group_id=?::uuid",
                Integer.class,
                groupId))
        .isEqualTo(2);
    data(post(path + "/enrollments/" + eid + "/remove", "", teacher.token(), teacher.tenantId()));
    HttpResponse<String> detailResponse = get(groupPath, teacher.token(), teacher.tenantId());
    assertMatches("getStudentGroup", 200, detailResponse);
    JsonNode detail = data(detailResponse);
    assertThat(detail.path("memberCount").asInt()).isZero();
    assertThat(detail.path("members").get(0).path("enrollmentStatus").asString())
        .isEqualTo("REMOVED");
    assertThat(recipients.currentRecipientStudentIds(context(teacher), classId, gid)).isEmpty();
    HttpResponse<String> invalid =
        post(groupPath + "/members", body, teacher.token(), teacher.tenantId());
    assertMatches("addStudentGroupMembers", 422, invalid);
    assertThat(invalid.body()).contains("STUDENT_GROUP_MEMBER_NOT_IN_CLASSROOM");
    data(post(path + "/enrollments/" + eid + "/restore", "", teacher.token(), teacher.tenantId()));
    assertThat(
            data(get(groupPath, teacher.token(), teacher.tenantId())).path("memberCount").asInt())
        .isEqualTo(1);
    assertThat(recipients.currentRecipientStudentIds(context(teacher), classId, gid))
        .containsExactly(sid);
    jdbc.update(
        "update classroom.enrollment_periods set ended_at=greatest(started_at, now()),end_status='REMOVED' "
            + "where enrollment_id=?::uuid and ended_at is null",
        eid);
    assertThat(recipients.currentRecipientStudentIds(context(teacher), classId, gid)).isEmpty();
    data(post(path + "/archive", "", teacher.token(), teacher.tenantId()));
    assertThat(get(groupPath, teacher.token(), teacher.tenantId()).statusCode()).isEqualTo(200);
    assertThat(
            patch(groupPath, "{\"name\":\"X\"}", teacher.token(), teacher.tenantId()).statusCode())
        .isEqualTo(409);
    assertThat(post(groupPath + "/members", body, teacher.token(), teacher.tenantId()).statusCode())
        .isEqualTo(409);
    assertThat(delete(groupPath + "/members/" + eid, teacher).statusCode()).isEqualTo(409);
  }

  @Test
  void tenantRoleAndBatchValidationBoundaries() throws Exception {
    Session teacher = session(registerTeacher("boundaries-" + UUID.randomUUID() + "@example.test"));
    Session outsider = session(registerTeacher("outsider-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    JsonNode classroom = classroom(teacher);
    String path = path(classroom);
    String groupId =
        data(post(path + "/groups", "{\"name\":\"Nhóm\"}", teacher.token(), teacher.tenantId()))
            .path("id")
            .asString();
    String gp = path + "/groups/" + groupId;
    assertThat(get(path + "/groups", teacher.token(), null).statusCode()).isEqualTo(400);
    assertThat(get(path + "/groups", teacher.token(), outsider.tenantId()).statusCode())
        .isEqualTo(403);
    assertThat(get(gp, outsider.token(), outsider.tenantId()).statusCode()).isEqualTo(404);
    assertThat(get(path + "/groups", student.token(), teacher.tenantId()).statusCode())
        .isEqualTo(403);
    assertThat(get(path + "/groups", student.token(), student.tenantId()).statusCode())
        .isEqualTo(403);
    JsonNode otherClass = classroom(teacher);
    String otherEnrollment = join(student, otherClass).path("id").asString();
    String foreignEnrollment = join(student, classroom(outsider)).path("id").asString();
    for (String eid : List.of(otherEnrollment, foreignEnrollment)) {
      HttpResponse<String> result =
          post(
              gp + "/members",
              json.writeValueAsString(Map.of("enrollmentIds", List.of(eid))),
              teacher.token(),
              teacher.tenantId());
      assertThat(result.statusCode()).isEqualTo(422);
      assertThat(result.body()).contains("STUDENT_GROUP_MEMBER_NOT_IN_CLASSROOM");
    }
    assertThat(data(get(gp, teacher.token(), teacher.tenantId())).path("members").size()).isZero();
    assertThat(
            post(
                    gp + "/members",
                    json.writeValueAsString(
                        Map.of(
                            "enrollmentIds", java.util.Collections.nCopies(101, otherEnrollment))),
                    teacher.token(),
                    teacher.tenantId())
                .statusCode())
        .isEqualTo(422);
    assertThat(
            post(
                    path + "/groups",
                    json.writeValueAsString(
                        Map.of(
                            "name",
                            java.text.Normalizer.normalize(
                                "ế".repeat(100), java.text.Normalizer.Form.NFD))),
                    teacher.token(),
                    teacher.tenantId())
                .statusCode())
        .isEqualTo(201);
    HttpResponse<String> invalidName =
        post(
            path + "/groups",
            json.writeValueAsString(Map.of("name", "ế".repeat(101))),
            teacher.token(),
            teacher.tenantId());
    assertThat(invalidName.statusCode()).isEqualTo(422);
    assertThat(invalidName.body()).contains("STUDENT_GROUP_NAME_INVALID");
  }

  @Test
  void readOnlyPermissionsMaskEmailAndRecheckMembership() throws Exception {
    Session teacher = session(registerTeacher("read-only-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    JsonNode classroom = classroom(teacher);
    String path = path(classroom);
    String groupId =
        data(post(path + "/groups", "{\"name\":\"Nhóm 1\"}", teacher.token(), teacher.tenantId()))
            .path("id")
            .asString();
    String gp = path + "/groups/" + groupId;
    String eid = join(student, classroom).path("id").asString();
    String body = json.writeValueAsString(Map.of("enrollmentIds", List.of(eid)));
    data(post(gp + "/members", body, teacher.token(), teacher.tenantId()));
    UUID teacherId = context(teacher).accountId();
    jdbc.update(
        "insert into identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) values (?,?::uuid,'CLASSROOM_ROSTER_EMAIL_READ','GRANT')",
        teacherId,
        teacher.tenantId());
    assertThat(
            data(get(gp, teacher.token(), teacher.tenantId()))
                .path("members")
                .get(0)
                .path("studentEmail")
                .isNull())
        .isFalse();
    jdbc.update(
        "update identity.account_permission_overrides set effect='DENY' where account_id=? and workspace_id=?::uuid and permission_code='CLASSROOM_ROSTER_EMAIL_READ'",
        teacherId,
        teacher.tenantId());
    JsonNode member = data(get(gp, teacher.token(), teacher.tenantId())).path("members").get(0);
    assertThat(member.path("studentEmail").isNull()).isTrue();
    assertThat(member.path("studentMaskedEmail").asString()).contains("*");
    data(patch(gp, "{\"name\":\"Nhóm mới\"}", teacher.token(), teacher.tenantId()));
    assertThat(
            jdbc.queryForObject(
                "select updated_by from classroom.student_groups where id=?::uuid",
                UUID.class,
                groupId))
        .isEqualTo(teacherId);
    java.sql.Timestamp updated =
        jdbc.queryForObject(
            "select updated_at from classroom.student_groups where id=?::uuid",
            java.sql.Timestamp.class,
            groupId);
    data(patch(gp, "{\"name\":\" Nhóm mới \"}", teacher.token(), teacher.tenantId()));
    assertThat(
            jdbc.queryForObject(
                "select updated_at from classroom.student_groups where id=?::uuid",
                java.sql.Timestamp.class,
                groupId))
        .isEqualTo(updated);
    jdbc.update(
        "insert into identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) values (?,?::uuid,'CLASSROOM_MANAGE','DENY')",
        teacherId,
        teacher.tenantId());
    assertThat(get(gp, teacher.token(), teacher.tenantId()).statusCode()).isEqualTo(200);
    assertThat(
            post(path + "/groups", "{\"name\":\"X\"}", teacher.token(), teacher.tenantId())
                .statusCode())
        .isEqualTo(403);
    assertThat(patch(gp, "{\"name\":\"X\"}", teacher.token(), teacher.tenantId()).statusCode())
        .isEqualTo(403);
    assertThat(post(gp + "/members", body, teacher.token(), teacher.tenantId()).statusCode())
        .isEqualTo(403);
    assertThat(delete(gp + "/members/" + eid, teacher).statusCode()).isEqualTo(403);
    jdbc.update(
        "update identity.memberships set status='SUSPENDED' where account_id=? and workspace_id=?::uuid",
        teacherId,
        teacher.tenantId());
    assertThat(get(gp, teacher.token(), teacher.tenantId()).statusCode()).isEqualTo(403);
  }

  private HttpResponse<String> registerStudent() throws Exception {
    return TestAccounts.registerVerified(
        client,
        port,
        accountMail,
        "join-student-" + UUID.randomUUID() + "@example.test",
        "long-test-password-123",
        "LEARNING");
  }

  private HttpResponse<String> registerTeacher(String email) throws Exception {
    return TestAccounts.registerVerified(
        client, port, accountMail, email, "long-test-password-123", "TEACHING");
  }

  private Session session(HttpResponse<String> response) throws Exception {
    JsonNode body = json.readTree(response.body()).path("data");
    return new Session(
        body.path("accessToken").asString(),
        body.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> post(String path, String body, String token, String tenantId)
      throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .timeout(java.time.Duration.ofSeconds(path.equals("/api/v1/auth/register") ? 30 : 8))
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (!path.equals("/api/v1/classrooms/join") && !path.equals("/api/v1/classrooms/join-preview"))
      builder.header("Idempotency-Key", UUID.randomUUID().toString());
    if (token != null) builder.header("Authorization", "Bearer " + token);
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(String path, String token, String tenantId) throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .GET();
    if (tenantId != null) builder.header("X-Tenant-Id", tenantId);
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> patch(String path, String body, String token, String tenantId)
      throws Exception {
    Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .header("X-Tenant-Id", tenantId)
            .method("PATCH", HttpRequest.BodyPublishers.ofString(body));
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> delete(String path, Session teacher) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + teacher.token())
            .header("X-Tenant-Id", teacher.tenantId())
            .DELETE()
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    assertThat(response.statusCode()).withFailMessage(response.body()).isBetween(200, 201);
    return json.readTree(response.body()).path("data");
  }

  private JsonNode classroom(Session teacher) throws Exception {
    return data(
        post(
            "/api/v1/classrooms",
            "{\"name\":\"Lớp nhóm\",\"subject\":\"Toán\"}",
            teacher.token(),
            teacher.tenantId()));
  }

  private String path(JsonNode classroom) {
    return "/api/v1/classrooms/" + classroom.path("id").asString();
  }

  private JsonNode join(Session student, JsonNode classroom) throws Exception {
    String code = classroom.path("joinCode").asString();
    data(
        post(
            "/api/v1/classrooms/join-preview",
            json.writeValueAsString(Map.of("code", code)),
            student.token(),
            student.tenantId()));
    return data(
        post(
            "/api/v1/classrooms/join",
            json.writeValueAsString(
                Map.of("code", code, "classroomId", classroom.path("id").asString())),
            student.token(),
            student.tenantId()));
  }

  private TenantContext context(Session teacher) {
    UUID account =
        jdbc.queryForObject(
            "select created_by from classroom.student_groups where workspace_id=?::uuid limit 1",
            UUID.class,
            teacher.tenantId());
    return new TenantContext(UUID.fromString(teacher.tenantId()), account, "groups-test");
  }

  private record Session(String token, String tenantId) {}
}
