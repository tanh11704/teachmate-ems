package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.util.Map;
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
class ClassroomOnboardingTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherCanCreateFirstClassInPersonalWorkspaceWithoutOrganizationOrBilling()
      throws Exception {
    String email = "first-class-" + UUID.randomUUID() + "@example.test";
    HttpResponse<String> registration = registerTeacher(email);
    assertThat(registration.statusCode()).isEqualTo(201);
    JsonNode session = json.readTree(registration.body()).path("data");
    String token = session.path("accessToken").asString();
    JsonNode workspace = session.path("user").path("memberships").get(0);
    String workspaceId = workspace.path("workspaceId").asString();
    assertThat(workspace.path("roles").toString()).contains("TEACHER");
    assertThat(
            jdbc.queryForObject(
                "SELECT type FROM organization.workspaces WHERE id = ?::uuid",
                String.class,
                workspaceId))
        .isEqualTo("PERSONAL");

    HttpResponse<String> created =
        post(
            "/api/v1/classrooms",
            "{\"name\":\"Toán 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            token,
            workspaceId);
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode classroom = json.readTree(created.body()).path("data");
    assertThat(classroom.path("name").asString()).isEqualTo("Toán 12A1");
    assertThat(classroom.path("workspaceId").asString()).isEqualTo(workspaceId);
    assertThat(classroom.path("joinCode").asString()).matches("[A-Z2-9]{8}");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.classrooms WHERE workspace_id = ?::uuid",
                Integer.class,
                workspaceId))
        .isEqualTo(1);

    HttpResponse<String> listed = get("/api/v1/classrooms", token, workspaceId);
    assertThat(listed.statusCode()).isEqualTo(200);
    assertThat(listed.body()).contains("Toán 12A1", classroom.path("joinCode").asString());
    Map<String, Object> outboxEvent =
        jdbc.queryForMap(
            """
            SELECT event_type, tenant_id, aggregate_id, status, payload
            FROM platform.domain_event_outbox WHERE aggregate_id = ?::uuid
            """,
            classroom.path("id").asString());
    assertThat(outboxEvent.get("event_type")).isEqualTo("classroom.created");
    assertThat(outboxEvent.get("tenant_id").toString()).isEqualTo(workspaceId);
    assertThat(outboxEvent.get("aggregate_id").toString())
        .isEqualTo(classroom.path("id").asString());
    assertThat(outboxEvent.get("status")).isEqualTo("PENDING");
    assertThat(outboxEvent.get("payload").toString())
        .contains(workspaceId, classroom.path("id").asString());
  }

  @Test
  void rejectsCrossTenantHeadersAndHidesDirectObjectReferences() throws Exception {
    Session first = session(registerTeacher("tenant-a-" + UUID.randomUUID() + "@example.test"));
    Session second = session(registerTeacher("tenant-b-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> created =
        post(
            "/api/v1/classrooms",
            "{\"name\":\"Lớp tenant A\",\"subject\":\"Vật lý\"}",
            first.token(),
            first.tenantId());
    String classroomId = json.readTree(created.body()).path("data").path("id").asString();

    HttpResponse<String> missingTenantHeader = get("/api/v1/classrooms", first.token(), null);
    assertThat(missingTenantHeader.statusCode()).isEqualTo(400);
    assertThat(json.readTree(missingTenantHeader.body()).path("code").asString())
        .isEqualTo("TENANT_CONTEXT_REQUIRED");

    HttpResponse<String> forgedTenantHeader =
        get("/api/v1/classrooms", first.token(), second.tenantId());
    assertThat(forgedTenantHeader.statusCode()).isEqualTo(403);
    assertThat(json.readTree(forgedTenantHeader.body()).path("code").asString())
        .isEqualTo("CROSS_TENANT_ACCESS_DENIED");

    HttpResponse<String> directObjectReference =
        get("/api/v1/classrooms/" + classroomId, second.token(), second.tenantId());
    assertThat(directObjectReference.statusCode()).isEqualTo(404);
    assertThat(directObjectReference.body()).doesNotContain("Lớp tenant A", first.tenantId());
  }

  @Test
  void teacherCanEditArchiveAndCloneClassWithinTenantBoundary() throws Exception {
    Session teacher = session(registerTeacher("lifecycle-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> created =
        post(
            "/api/v1/classrooms",
            "{\"name\":\"Toán 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            teacher.token(),
            teacher.tenantId());
    JsonNode original = json.readTree(created.body()).path("data");
    String classroomId = original.path("id").asString();
    String originalJoinCode = original.path("joinCode").asString();
    jdbc.update(
        "UPDATE classroom.classrooms SET capacity = 25, consent_required = TRUE, join_code_expires_at = '2026-12-01T00:00:00Z' WHERE id = ?::uuid",
        classroomId);

    HttpResponse<String> updated =
        patch(
            "/api/v1/classrooms/" + classroomId,
            "{\"name\":\"Toán nâng cao 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            teacher.token(),
            teacher.tenantId());
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(updated.body()).contains("Toán nâng cao 12A1");

    HttpResponse<String> archived =
        post(
            "/api/v1/classrooms/" + classroomId + "/archive",
            "",
            teacher.token(),
            teacher.tenantId());
    assertThat(archived.statusCode()).isEqualTo(200);
    Map<String, Object> policy =
        jdbc.queryForMap(
            "SELECT capacity, consent_required, join_code_expires_at FROM classroom.classrooms WHERE id = ?::uuid",
            classroomId);
    assertThat(policy.get("capacity")).isEqualTo(25);
    assertThat(policy.get("consent_required")).isEqualTo(true);
    assertThat(((java.sql.Timestamp) policy.get("join_code_expires_at")).toInstant())
        .isEqualTo(java.time.Instant.parse("2026-12-01T00:00:00Z"));
    assertThat(json.readTree(archived.body()).path("data").path("status").asString())
        .isEqualTo("ARCHIVED");

    HttpResponse<String> rejectedEdit =
        patch(
            "/api/v1/classrooms/" + classroomId,
            "{\"name\":\"Không được sửa\",\"subject\":\"Toán học\"}",
            teacher.token(),
            teacher.tenantId());
    assertThat(rejectedEdit.statusCode()).isEqualTo(409);
    assertThat(json.readTree(rejectedEdit.body()).path("code").asString())
        .isEqualTo("CLASSROOM_ARCHIVED");

    HttpResponse<String> cloned =
        post(
            "/api/v1/classrooms/" + classroomId + "/clone",
            "{\"name\":\"Toán 12A2\"}",
            teacher.token(),
            teacher.tenantId());
    assertThat(cloned.statusCode()).isEqualTo(201);
    JsonNode clone = json.readTree(cloned.body()).path("data");
    assertThat(clone.path("id").asString()).isNotEqualTo(classroomId);
    assertThat(clone.path("joinCode").asString()).isNotEqualTo(originalJoinCode);
    assertThat(clone.path("status").asString()).isEqualTo("ACTIVE");
    assertThat(clone.path("name").asString()).isEqualTo("Toán 12A2");
  }

  @Test
  void studentConfirmsClassAndJoinsOnceWithoutDiagnosticOrWorkspacePrivileges() throws Exception {
    Session teacher =
        session(registerTeacher("join-teacher-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> registered = registerStudent();
    Session student = session(registered);
    String studentId =
        json.readTree(registered.body()).path("data").path("user").path("id").asString();
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp đang học\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String classroomId = classroom.path("id").asString();
    String code = classroom.path("joinCode").asString();
    String previewBody = "{\"code\":\"" + code + "\"}";
    HttpResponse<String> preview =
        post("/api/v1/classrooms/join-preview", previewBody, student.token(), student.tenantId());
    assertThat(preview.statusCode()).isEqualTo(200);
    assertThat(preview.body()).contains("Lớp đang học").doesNotContain("joinCode", "workspaceId");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.enrollments WHERE classroom_id = ?::uuid",
                Integer.class,
                classroomId))
        .isZero();
    String joinBody = "{\"code\":\"" + code + "\",\"classroomId\":\"" + classroomId + "\"}";
    HttpResponse<String> first =
        post("/api/v1/classrooms/join", joinBody, student.token(), student.tenantId());
    assertThat(first.statusCode()).isEqualTo(200);
    JsonNode enrolled = json.readTree(first.body()).path("data");
    assertThat(enrolled.path("status").asString()).isEqualTo("ACTIVE");
    assertThat(java.time.Instant.parse(enrolled.path("joinedAt").asString()))
        .isBeforeOrEqualTo(java.time.Instant.now());
    HttpResponse<String> repeated =
        post("/api/v1/classrooms/join", joinBody, student.token(), student.tenantId());
    assertThat(json.readTree(repeated.body()).path("data")).isEqualTo(enrolled);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.enrollments WHERE classroom_id = ?::uuid",
                Integer.class,
                classroomId))
        .isEqualTo(1);
    HttpResponse<String> roster =
        get(
            "/api/v1/classrooms/" + classroomId + "/enrollments",
            teacher.token(),
            teacher.tenantId());
    assertThat(roster.statusCode()).isEqualTo(200);
    assertThat(roster.body())
        .contains(studentId, "studentEmail", enrolled.path("joinedAt").asString());
    assertThat(
            get(
                    "/api/v1/classrooms/" + classroomId + "/enrollments",
                    student.token(),
                    student.tenantId())
                .statusCode())
        .isEqualTo(403);
    assertThat(
            get("/api/v1/classrooms/" + classroomId, student.token(), teacher.tenantId())
                .statusCode())
        .isEqualTo(403);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM platform.domain_event_outbox WHERE aggregate_id = ?::uuid",
                Integer.class,
                classroomId))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid",
                Integer.class,
                studentId,
                teacher.tenantId()))
        .isZero();
  }

  @Test
  void rejectsInvalidExpiredArchivedFullConsentAndRevokedStudentMembership() throws Exception {
    Session teacher =
        session(registerTeacher("reject-teacher-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> registered = registerStudent();
    Session student = session(registered);
    String studentId =
        json.readTree(registered.body()).path("data").path("user").path("id").asString();
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp kiểm tra\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    String code = classroom.path("joinCode").asString();
    String body = "{\"code\":\"" + code + "\",\"classroomId\":\"" + id + "\"}";
    assertJoinProblem(
        student,
        "{\"code\":\"ZZZZZZZZ\",\"classroomId\":\"" + id + "\"}",
        404,
        "CLASSROOM_JOIN_CODE_INVALID");
    assertJoinProblem(student, "{\"code\":\"bad\"}", 422, "VALIDATION_ERROR");
    assertJoinProblem(
        student,
        "{\"code\":\"" + code + "\",\"classroomId\":\"" + UUID.randomUUID() + "\"}",
        404,
        "CLASSROOM_JOIN_CODE_INVALID");
    jdbc.update(
        "UPDATE classroom.classrooms SET join_code_expires_at = now() - interval '1 second' WHERE id = ?::uuid",
        id);
    assertJoinProblem(student, body, 404, "CLASSROOM_JOIN_CODE_INVALID");
    jdbc.update(
        "UPDATE classroom.classrooms SET join_code_expires_at = NULL, status = 'ARCHIVED' WHERE id = ?::uuid",
        id);
    assertJoinProblem(student, body, 409, "CLASSROOM_ARCHIVED");
    jdbc.update(
        "UPDATE classroom.classrooms SET status = 'ACTIVE', consent_required = TRUE WHERE id = ?::uuid",
        id);
    assertJoinProblem(student, body, 403, "CLASSROOM_CONSENT_REQUIRED");
    jdbc.update(
        "INSERT INTO classroom.join_consents(workspace_id, student_id, approved_by, approved_at) VALUES (?::uuid, ?::uuid, ?::uuid, now())",
        teacher.tenantId(),
        studentId,
        studentId);
    assertThat(
            post(
                    "/api/v1/classrooms/join-preview",
                    "{\"code\":\"" + code + "\"}",
                    student.token(),
                    student.tenantId())
                .statusCode())
        .isEqualTo(200);
    jdbc.update(
        "UPDATE classroom.join_consents SET revoked_at = now() WHERE workspace_id = ?::uuid AND student_id = ?::uuid",
        teacher.tenantId(),
        studentId);
    assertJoinProblem(student, body, 403, "CLASSROOM_CONSENT_REQUIRED");
    jdbc.update(
        "UPDATE classroom.classrooms SET consent_required = FALSE, capacity = 1 WHERE id = ?::uuid",
        id);
    jdbc.update(
        "INSERT INTO classroom.enrollments(id, workspace_id, classroom_id, student_id, status) VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 'ACTIVE')",
        UUID.randomUUID().toString(),
        teacher.tenantId(),
        id,
        json.readTree(registerStudent().body()).path("data").path("user").path("id").asString());
    assertJoinProblem(student, body, 409, "CLASSROOM_FULL");
    assertJoinProblem(teacher, body, 403, "ACCESS_DENIED");
    jdbc.update(
        "INSERT INTO identity.memberships(id, account_id, workspace_id, role, status) VALUES (?::uuid, ?::uuid, ?::uuid, 'STUDENT', 'SUSPENDED')",
        UUID.randomUUID().toString(),
        studentId,
        teacher.tenantId());
    assertJoinProblem(student, body, 403, "CLASSROOM_JOIN_FORBIDDEN");
    jdbc.update(
        "DELETE FROM identity.memberships WHERE account_id = ?::uuid AND workspace_id = ?::uuid",
        studentId,
        teacher.tenantId());
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ?::uuid",
        studentId);
    assertJoinProblem(student, body, 403, "CLASSROOM_JOIN_FORBIDDEN");
  }

  @Test
  void concurrentJoinsRespectCapacityAndDoNotDuplicateEnrollment() throws Exception {
    Session teacher =
        session(registerTeacher("race-teacher-" + UUID.randomUUID() + "@example.test"));
    Session firstStudent = session(registerStudent());
    Session secondStudent = session(registerStudent());
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp một chỗ\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    jdbc.update("UPDATE classroom.classrooms SET capacity = 1 WHERE id = ?::uuid", id);
    String body =
        "{\"code\":\""
            + classroom.path("joinCode").asString()
            + "\",\"classroomId\":\""
            + id
            + "\"}";
    java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
    try (java.util.concurrent.ExecutorService pool =
        java.util.concurrent.Executors.newFixedThreadPool(3)) {
      java.util.List<java.util.concurrent.Future<Integer>> futures = new java.util.ArrayList<>();
      for (Session student : java.util.List.of(firstStudent, firstStudent, secondStudent)) {
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  return post("/api/v1/classrooms/join", body, student.token(), student.tenantId())
                      .statusCode();
                }));
      }
      start.countDown();
      java.util.List<Integer> statuses = new java.util.ArrayList<>();
      for (java.util.concurrent.Future<Integer> future : futures)
        statuses.add(future.get(15, java.util.concurrent.TimeUnit.SECONDS));
      assertThat(statuses).contains(200, 409).allMatch(status -> status == 200 || status == 409);
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.enrollments WHERE classroom_id = ?::uuid",
                Integer.class,
                id))
        .isEqualTo(1);
    Session otherTeacher =
        session(registerTeacher("roster-other-" + UUID.randomUUID() + "@example.test"));
    assertThat(
            get(
                    "/api/v1/classrooms/" + id + "/enrollments",
                    otherTeacher.token(),
                    otherTeacher.tenantId())
                .statusCode())
        .isEqualTo(404);
  }

  private void assertJoinProblem(Session student, String body, int status, String code)
      throws Exception {
    HttpResponse<String> response =
        post("/api/v1/classrooms/join", body, student.token(), student.tenantId());
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type").orElse(""))
        .contains("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo(code);
    assertThat(problem.path("correlationId").asString()).isNotBlank();
  }

  private HttpResponse<String> registerStudent() throws Exception {
    return post(
        "/api/v1/auth/register",
        "{\"email\":\"join-student-"
            + UUID.randomUUID()
            + "@example.test\",\"password\":\"long-test-password-123\",\"intent\":\"LEARNING\"}",
        null,
        null);
  }

  private HttpResponse<String> registerTeacher(String email) throws Exception {
    return post(
        "/api/v1/auth/register",
        "{\"email\":\""
            + email
            + "\",\"password\":\"long-test-password-123\",\"intent\":\"TEACHING\"}",
        null,
        null);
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
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .POST(HttpRequest.BodyPublishers.ofString(body));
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

  private record Session(String token, String tenantId) {}
}
