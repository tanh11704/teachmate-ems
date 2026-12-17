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
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import({
  TestcontainersConfiguration.class,
  ClassroomOnboardingTests.NanosecondClockConfiguration.class
})
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClassroomOnboardingTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;

  @Autowired JdbcTemplate jdbc;

  @Autowired javax.sql.DataSource dataSource;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void teacherCanCreateFirstClassInPersonalWorkspaceWithoutOrganizationOrBilling()
      throws Exception {
    String email = "first-class-" + UUID.randomUUID() + "@example.test";
    HttpResponse<String> registration = registerTeacher(email);
    assertThat(registration.statusCode()).isEqualTo(200);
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
    assertMatches("createClassroom", 201, created);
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
    assertMatches("listClassrooms", 200, listed);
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
    assertMatches(
        "createClassroomLegacy",
        201,
        post(
            "/api/v1/classrooms/" + UUID.randomUUID(),
            "{\"name\":\"Lớp tương thích\",\"subject\":\"Toán\"}",
            token,
            workspaceId));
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
    assertMatches("listClassrooms", 400, missingTenantHeader);
    assertThat(json.readTree(missingTenantHeader.body()).path("code").asString())
        .isEqualTo("TENANT_CONTEXT_REQUIRED");

    HttpResponse<String> forgedTenantHeader =
        get("/api/v1/classrooms", first.token(), second.tenantId());
    assertMatches("listClassrooms", 403, forgedTenantHeader);
    assertThat(json.readTree(forgedTenantHeader.body()).path("code").asString())
        .isEqualTo("CROSS_TENANT_ACCESS_DENIED");

    HttpResponse<String> directObjectReference =
        get("/api/v1/classrooms/" + classroomId, second.token(), second.tenantId());
    assertMatches("getClassroom", 404, directObjectReference);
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
        "UPDATE classroom.classrooms SET capacity = 25, join_code_expires_at = '2026-12-01T00:00:00Z' WHERE id = ?::uuid",
        classroomId);

    HttpResponse<String> updated =
        patch(
            "/api/v1/classrooms/" + classroomId,
            "{\"name\":\"Toán nâng cao 12A1\",\"subject\":\"Toán học\",\"gradeLevel\":\"Lớp 12\"}",
            teacher.token(),
            teacher.tenantId());
    assertMatches("updateClassroom", 200, updated);
    assertThat(updated.body()).contains("Toán nâng cao 12A1");

    HttpResponse<String> archived =
        post(
            "/api/v1/classrooms/" + classroomId + "/archive",
            "",
            teacher.token(),
            teacher.tenantId());
    assertMatches("archiveClassroom", 200, archived);
    Map<String, Object> policy =
        jdbc.queryForMap(
            "SELECT capacity, join_code_expires_at FROM classroom.classrooms WHERE id = ?::uuid",
            classroomId);
    assertThat(policy.get("capacity")).isEqualTo(25);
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
    assertMatches("updateClassroom", 409, rejectedEdit);
    assertThat(json.readTree(rejectedEdit.body()).path("code").asString())
        .isEqualTo("CLASSROOM_ARCHIVED");

    HttpResponse<String> cloned =
        post(
            "/api/v1/classrooms/" + classroomId + "/clone",
            "{\"name\":\"Toán 12A2\"}",
            teacher.token(),
            teacher.tenantId());
    assertMatches("cloneClassroom", 201, cloned);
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
    assertThat(
            json.readTree(registered.body())
                .path("data")
                .path("user")
                .path("memberships")
                .get(0)
                .path("workspaceType")
                .asString())
        .isEqualTo("ACCOUNT");
    assertThat(
            post(
                    "/api/v1/classrooms",
                    "{\"name\":\"Không được tạo\",\"subject\":\"Toán\"}",
                    student.token(),
                    student.tenantId())
                .statusCode())
        .isEqualTo(403);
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
    assertMatches("previewClassroomJoin", 200, preview);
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
    assertMatches("joinClassroom", 200, first);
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
    assertMatches("listClassroomEnrollments", 200, roster);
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
  void rejectsInvalidExpiredArchivedFullAndRevokedStudentMembership() throws Exception {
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
        "UPDATE classroom.classrooms SET join_code_expires_at = NULL, status = 'ARCHIVED', archived_at = now() WHERE id = ?::uuid",
        id);
    assertJoinProblem(student, body, 409, "CLASSROOM_ARCHIVED");
    jdbc.update(
        "UPDATE classroom.classrooms SET status = 'ACTIVE', archived_at = NULL, capacity = 1 WHERE id = ?::uuid",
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
    assertJoinProblem(student, body, 403, "ACCESS_DENIED");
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

  @Test
  void previewDoesNotWaitForClassroomWriteLockAndJoinTimesOutSafely() throws Exception {
    Session teacher =
        session(registerTeacher("lock-teacher-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp đang bận\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    String code = classroom.path("joinCode").asString();
    try (java.sql.Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      try (java.sql.PreparedStatement statement =
          connection.prepareStatement(
              "SELECT id FROM classroom.classrooms WHERE id = ? FOR UPDATE")) {
        statement.setObject(1, UUID.fromString(id));
        try (java.sql.ResultSet locked = statement.executeQuery()) {
          assertThat(locked.next()).isTrue();
          long started = System.nanoTime();
          HttpResponse<String> preview =
              post(
                  "/api/v1/classrooms/join-preview",
                  "{\"code\":\"" + code + "\"}",
                  student.token(),
                  student.tenantId());
          assertThat(preview.statusCode()).isEqualTo(200);
          assertThat(java.time.Duration.ofNanos(System.nanoTime() - started))
              .isLessThan(java.time.Duration.ofSeconds(2));
          assertJoinProblem(
              student,
              "{\"code\":\"" + code + "\",\"classroomId\":\"" + id + "\"}",
              409,
              "CLASSROOM_JOIN_BUSY");
        }
      } finally {
        connection.rollback();
      }
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM classroom.enrollments WHERE classroom_id = ?::uuid",
                Integer.class,
                id))
        .isZero();
    assertThat(
            post(
                    "/api/v1/classrooms/join",
                    "{\"code\":\"" + code + "\",\"classroomId\":\"" + id + "\"}",
                    student.token(),
                    student.tenantId())
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void rosterPagesAreBoundedOrderedAndValidatePageSize() throws Exception {
    Session teacher =
        session(registerTeacher("pages-teacher-" + UUID.randomUUID() + "@example.test"));
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp phân trang\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    for (int index = 0; index < 3; index++) {
      String studentId =
          json.readTree(registerStudent().body()).path("data").path("user").path("id").asString();
      jdbc.update(
          "INSERT INTO classroom.enrollments(id, workspace_id, classroom_id, student_id, status, joined_at) VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 'ACTIVE', ?)",
          UUID.randomUUID().toString(),
          teacher.tenantId(),
          id,
          studentId,
          java.sql.Timestamp.from(
              java.time.Instant.parse("2026-10-18T00:00:00Z").plusSeconds(index)));
    }
    String path = "/api/v1/classrooms/" + id + "/enrollments";
    JsonNode first =
        json.readTree(get(path + "?page=0&size=2", teacher.token(), teacher.tenantId()).body())
            .path("data");
    JsonNode second =
        json.readTree(get(path + "?page=1&size=2", teacher.token(), teacher.tenantId()).body())
            .path("data");
    assertThat(first.path("items").size()).isEqualTo(2);
    assertThat(first.path("totalItems").asInt()).isEqualTo(3);
    assertThat(first.path("hasNext").asBoolean()).isTrue();
    assertThat(second.path("items").size()).isEqualTo(1);
    assertThat(second.path("hasNext").asBoolean()).isFalse();
    assertThat(second.path("items").get(0).path("id"))
        .isNotEqualTo(first.path("items").get(0).path("id"));
    for (String query : java.util.List.of("?size=101", "?size=0", "?page=-1")) {
      HttpResponse<String> invalid = get(path + query, teacher.token(), teacher.tenantId());
      assertThat(invalid.statusCode()).isEqualTo(422);
      assertThat(json.readTree(invalid.body()).path("errors").size()).isPositive();
    }
  }

  @Test
  void teacherManagesCodesCapacityRemovalAndStudentCanListAndWithdrawWithDurableEvents()
      throws Exception {
    Session teacher =
        session(registerTeacher("controls-teacher-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> registered = registerStudent();
    Session first = session(registered);
    Session second = session(registerStudent());
    String firstEmail =
        json.readTree(registered.body()).path("data").path("user").path("email").asString();
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp có điều kiện\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    String path = "/api/v1/classrooms/" + id;
    assertMatches(
        "configureClassroomJoin",
        200,
        put(path + "/join-settings", "{\"capacity\":1,\"joinCodeExpiresAt\":null}", teacher));
    assertMatches(
        "getClassroomJoinSettings",
        200,
        get(path + "/join-settings", teacher.token(), teacher.tenantId()));
    String oldCode = classroom.path("joinCode").asString();
    HttpResponse<String> rotated =
        post(path + "/join-code/rotate", "", teacher.token(), teacher.tenantId());
    assertMatches("rotateClassroomJoinCode", 200, rotated);
    String code = json.readTree(rotated.body()).path("data").path("joinCode").asString();
    assertThat(code).isNotBlank().isNotEqualTo(oldCode);
    assertJoinProblem(
        first,
        "{\"code\":\"" + oldCode + "\",\"classroomId\":\"" + id + "\"}",
        404,
        "CLASSROOM_JOIN_CODE_INVALID");
    String body = "{\"code\":\"" + code + "\",\"classroomId\":\"" + id + "\"}";
    HttpResponse<String> joined =
        post("/api/v1/classrooms/join", body, first.token(), first.tenantId());
    assertThat(joined.statusCode()).isEqualTo(200);
    String enrollmentId = json.readTree(joined.body()).path("data").path("id").asString();
    assertThat(post("/api/v1/classrooms/join", body, first.token(), first.tenantId()).statusCode())
        .isEqualTo(200);
    assertJoinProblem(second, body, 409, "CLASSROOM_FULL");
    HttpResponse<String> ownEnrollments =
        get("/api/v1/classrooms/my-enrollments", first.token(), first.tenantId());
    assertMatches("listMyClassroomEnrollments", 200, ownEnrollments);
    assertThat(ownEnrollments.body()).contains("Lớp có điều kiện", enrollmentId);
    assertThat(get("/api/v1/classrooms/my-enrollments", second.token(), second.tenantId()).body())
        .doesNotContain(id, enrollmentId);
    HttpResponse<String> hidden = get(path + "/enrollments", teacher.token(), teacher.tenantId());
    assertThat(hidden.body()).doesNotContain(firstEmail);
    HttpResponse<String> classroomDetail = get(path, teacher.token(), teacher.tenantId());
    assertMatches("getClassroom", 200, classroomDetail);
    JsonNode card = json.readTree(classroomDetail.body()).path("data");
    assertThat(card.path("activeEnrollmentCount").asInt()).isEqualTo(1);
    assertThat(card.path("capacity").asInt()).isEqualTo(1);
    assertThat(
            json.readTree(get("/api/v1/classrooms", teacher.token(), teacher.tenantId()).body())
                .path("data")
                .get(0)
                .path("activeEnrollmentCount")
                .asInt())
        .isEqualTo(1);

    UUID teacherId =
        jdbc.queryForObject(
            "SELECT created_by FROM classroom.classrooms WHERE id=?::uuid", UUID.class, id);
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) VALUES (?,?::uuid,'CLASSROOM_ROSTER_EMAIL_READ','GRANT')",
        teacherId,
        teacher.tenantId());
    assertThat(get(path + "/enrollments", teacher.token(), teacher.tenantId()).body())
        .contains(firstEmail);
    jdbc.update(
        "UPDATE identity.account_permission_overrides SET effect='DENY' WHERE account_id=? AND workspace_id=?::uuid AND permission_code='CLASSROOM_ROSTER_EMAIL_READ'",
        teacherId,
        teacher.tenantId());
    assertThat(get(path + "/enrollments", teacher.token(), teacher.tenantId()).body())
        .doesNotContain(firstEmail);
    String removal = path + "/enrollments/" + enrollmentId + "/remove";
    assertThat(post(removal, "", first.token(), first.tenantId()).statusCode()).isEqualTo(403);
    assertMatches(
        "removeClassroomStudent", 200, post(removal, "", teacher.token(), teacher.tenantId()));
    assertThat(
            json.readTree(get(path, teacher.token(), teacher.tenantId()).body())
                .path("data")
                .path("activeEnrollmentCount")
                .asInt())
        .isZero();

    assertThat(post(removal, "", teacher.token(), teacher.tenantId()).statusCode()).isEqualTo(200);
    assertJoinProblem(first, body, 409, "CLASSROOM_ENROLLMENT_INACTIVE");
    HttpResponse<String> secondJoin =
        post("/api/v1/classrooms/join", body, second.token(), second.tenantId());
    assertThat(secondJoin.statusCode()).isEqualTo(200);
    String secondId = json.readTree(secondJoin.body()).path("data").path("id").asString();
    String withdrawal = "/api/v1/classrooms/my-enrollments/" + secondId + "/withdraw";
    assertThat(post(withdrawal, "", first.token(), first.tenantId()).statusCode()).isEqualTo(404);
    HttpResponse<String> withdrawn = post(withdrawal, "", second.token(), second.tenantId());
    assertMatches("withdrawClassroomEnrollment", 200, withdrawn);
    assertThat(withdrawn.body()).contains("WITHDRAWN");
    assertThat(post(withdrawal, "", second.token(), second.tenantId()).statusCode()).isEqualTo(200);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM platform.domain_event_outbox WHERE event_type='classroom.enrollment.created' AND payload::jsonb->'payload'->>'classroomId'=?",
                Integer.class,
                id))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM platform.domain_event_outbox WHERE event_type='classroom.enrollment.status.changed' AND payload::jsonb->'payload'->>'classroomId'=?",
                Integer.class,
                id))
        .isEqualTo(2);
    assertThat(
            put(
                    path + "/join-settings",
                    "{\"capacity\":1,\"joinCodeExpiresAt\":\"2000-01-01T00:00:00Z\"}",
                    teacher)
                .statusCode())
        .isEqualTo(200);
    assertJoinProblem(first, body, 404, "CLASSROOM_JOIN_CODE_INVALID");
    assertThat(
            json.readTree(get(path, teacher.token(), teacher.tenantId()).body())
                .path("data")
                .path("joinCodeExpiresAt")
                .asString())
        .startsWith("2000-01-01");
  }

  @Test
  void withdrawnStudentsRejoinAndOnlyTeachersRestoreRemovedStudentsWithoutDuplicatingHistory()
      throws Exception {
    Session teacher = session(registerTeacher("rejoin-" + UUID.randomUUID() + "@example.test"));
    Session outsider = session(registerTeacher("outsider-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    Session other = session(registerStudent());
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp quay lại\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    String path = "/api/v1/classrooms/" + id;
    assertThat(
            put(path + "/join-settings", "{\"capacity\":1,\"joinCodeExpiresAt\":null}", teacher)
                .statusCode())
        .isEqualTo(200);
    String body =
        json.writeValueAsString(
            Map.of("code", classroom.path("joinCode").asString(), "classroomId", id));
    JsonNode original =
        json.readTree(
                post("/api/v1/classrooms/join", body, student.token(), student.tenantId()).body())
            .path("data");
    String enrollmentId = original.path("id").asString();
    String withdrawal = "/api/v1/classrooms/my-enrollments/" + enrollmentId + "/withdraw";
    assertThat(post(withdrawal, "", student.token(), student.tenantId()).statusCode())
        .isEqualTo(200);
    JsonNode otherJoined =
        json.readTree(post("/api/v1/classrooms/join", body, other.token(), other.tenantId()).body())
            .path("data");
    assertJoinProblem(student, body, 409, "CLASSROOM_FULL");
    assertThat(
            post(
                    "/api/v1/classrooms/my-enrollments/"
                        + otherJoined.path("id").asString()
                        + "/withdraw",
                    "",
                    other.token(),
                    other.tenantId())
                .statusCode())
        .isEqualTo(200);
    HttpResponse<String> preview =
        post(
            "/api/v1/classrooms/join-preview",
            json.writeValueAsString(Map.of("code", classroom.path("joinCode").asString())),
            student.token(),
            student.tenantId());
    assertThat(preview.statusCode()).isEqualTo(200);
    JsonNode rejoined =
        json.readTree(
                post("/api/v1/classrooms/join", body, student.token(), student.tenantId()).body())
            .path("data");
    assertThat(rejoined.path("id")).isEqualTo(original.path("id"));
    assertThat(rejoined.path("joinedAt")).isEqualTo(original.path("joinedAt"));
    assertThat(rejoined.path("status").asString()).isEqualTo("ACTIVE");
    assertThat(original.path("statusChangedAt").isNull()).isTrue();
    assertThat(
            java.time.Instant.parse(rejoined.path("statusChangedAt").asString()).getNano() % 1_000)
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT payload::jsonb->'payload'->>'changedAt' FROM platform.domain_event_outbox WHERE event_type='classroom.enrollment.status.changed' AND payload::jsonb->'payload'->>'enrollmentId'=? AND payload::jsonb->'payload'->>'status'='ACTIVE'",
                String.class,
                enrollmentId))
        .isEqualTo(rejoined.path("statusChangedAt").asString());

    assertThat(rejoined.path("statusChangedAt").asString()).isNotBlank();
    assertThat(java.time.Instant.parse(rejoined.path("statusChangedAt").asString()))
        .isAfter(java.time.Instant.parse(original.path("joinedAt").asString()));
    JsonNode ownAfterRejoin =
        json.readTree(
                get("/api/v1/classrooms/my-enrollments", student.token(), student.tenantId())
                    .body())
            .path("data")
            .path("items")
            .get(0);
    JsonNode rosterAfterRejoin =
        json.readTree(get(path + "/enrollments", teacher.token(), teacher.tenantId()).body())
            .path("data")
            .path("items")
            .get(0);
    assertThat(ownAfterRejoin.path("statusChangedAt")).isEqualTo(rejoined.path("statusChangedAt"));
    assertThat(rosterAfterRejoin.path("statusChangedAt"))
        .isEqualTo(rejoined.path("statusChangedAt"));
    JsonNode retry =
        json.readTree(
                post("/api/v1/classrooms/join", body, student.token(), student.tenantId()).body())
            .path("data");
    assertThat(retry.path("statusChangedAt")).isEqualTo(rejoined.path("statusChangedAt"));

    String enrollmentPath = path + "/enrollments/" + enrollmentId;
    assertThat(
            post(enrollmentPath + "/remove", "", teacher.token(), teacher.tenantId()).statusCode())
        .isEqualTo(200);
    assertJoinProblem(student, body, 409, "CLASSROOM_ENROLLMENT_INACTIVE");
    String restore = enrollmentPath + "/restore";
    assertThat(post(restore, "", student.token(), student.tenantId()).statusCode()).isEqualTo(403);
    assertThat(post(restore, "", outsider.token(), outsider.tenantId()).statusCode())
        .isEqualTo(404);
    assertThat(post("/api/v1/classrooms/join", body, other.token(), other.tenantId()).statusCode())
        .isEqualTo(200);
    HttpResponse<String> full = post(restore, "", teacher.token(), teacher.tenantId());
    assertMatches("restoreClassroomStudent", 409, full);
    assertThat(full.body()).contains("CLASSROOM_FULL");
    assertThat(
            post(
                    "/api/v1/classrooms/my-enrollments/"
                        + otherJoined.path("id").asString()
                        + "/withdraw",
                    "",
                    other.token(),
                    other.tenantId())
                .statusCode())
        .isEqualTo(200);
    // Teacher restoration is independent of admission-code expiry.
    assertThat(
            put(
                    path + "/join-settings",
                    "{\"capacity\":1,\"joinCodeExpiresAt\":\"2000-01-01T00:00:00Z\"}",
                    teacher)
                .statusCode())
        .isEqualTo(200);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=?::uuid AND workspace_id=?::uuid",
        original.path("studentId").asString(),
        student.tenantId());
    assertThat(post(restore, "", teacher.token(), teacher.tenantId()).statusCode()).isEqualTo(403);
    jdbc.update(
        "UPDATE identity.memberships SET status='ACTIVE' WHERE account_id=?::uuid AND workspace_id=?::uuid",
        original.path("studentId").asString(),
        student.tenantId());
    HttpResponse<String> restoredResponse = post(restore, "", teacher.token(), teacher.tenantId());
    assertMatches("restoreClassroomStudent", 200, restoredResponse);
    JsonNode restored = json.readTree(restoredResponse.body()).path("data");
    assertThat(restored.path("status").asString()).isEqualTo("ACTIVE");
    assertThat(restored.path("id")).isEqualTo(original.path("id"));
    assertThat(restored.path("joinedAt")).isEqualTo(original.path("joinedAt"));
    assertThat(java.time.Instant.parse(restored.path("statusChangedAt").asString()))
        .isAfter(java.time.Instant.parse(rejoined.path("statusChangedAt").asString()));
    assertThat(
            json.readTree(
                    get("/api/v1/classrooms/my-enrollments", student.token(), student.tenantId())
                        .body())
                .path("data")
                .path("items")
                .get(0)
                .path("statusChangedAt"))
        .isEqualTo(restored.path("statusChangedAt"));

    int eventsBeforeRetry = statusEventCount(id);
    assertThat(post(restore, "", teacher.token(), teacher.tenantId()).statusCode()).isEqualTo(200);
    assertThat(statusEventCount(id)).isEqualTo(eventsBeforeRetry);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM platform.domain_event_outbox WHERE event_type='classroom.enrollment.created' AND payload::jsonb->'payload'->>'classroomId'=?",
                Integer.class,
                id))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM platform.domain_event_outbox WHERE event_type='classroom.enrollment.status.changed' AND payload::jsonb->'payload'->>'classroomId'=? AND payload::jsonb->'payload'->>'status'='ACTIVE' AND payload::jsonb->>'schemaVersion'='2'",
                Integer.class,
                id))
        .isEqualTo(3);
    // Stop, rotate, then explicitly reopen: rotation must not silently open admission.
    JsonNode rotated =
        json.readTree(
                post(path + "/join-code/rotate", "", teacher.token(), teacher.tenantId()).body())
            .path("data");
    assertThat(rotated.path("joinCodeExpiresAt").asString()).startsWith("2000-01-01");
    String newBody =
        json.writeValueAsString(
            Map.of("code", rotated.path("joinCode").asString(), "classroomId", id));
    assertJoinProblem(student, newBody, 404, "CLASSROOM_JOIN_CODE_INVALID");
    assertThat(
            put(path + "/join-settings", "{\"capacity\":1,\"joinCodeExpiresAt\":null}", teacher)
                .statusCode())
        .isEqualTo(200);
    assertThat(
            post("/api/v1/classrooms/join", newBody, student.token(), student.tenantId())
                .statusCode())
        .isEqualTo(200);
    assertThat(post(path + "/archive", "", teacher.token(), teacher.tenantId()).statusCode())
        .isEqualTo(200);
    assertThat(post(restore, "", teacher.token(), teacher.tenantId()).statusCode()).isEqualTo(409);
  }

  private int statusEventCount(String classroomId) {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM platform.domain_event_outbox WHERE event_type='classroom.enrollment.status.changed' AND payload::jsonb->'payload'->>'classroomId'=?",
        Integer.class,
        classroomId);
  }

  @Test
  void studentSetsOwnDisplayNameAndTeacherSeesItWithoutEmailPermission() throws Exception {
    Session teacher = session(registerTeacher("names-" + UUID.randomUUID() + "@example.test"));
    HttpResponse<String> registration = registerStudent();
    Session student = session(registration);
    String email =
        json.readTree(registration.body()).path("data").path("user").path("email").asString();
    String profile = "/api/v1/auth/me/display-name";
    for (String name : java.util.List.of("", "   ", "x".repeat(101))) {
      assertThat(
              put(profile, json.writeValueAsString(Map.of("displayName", name)), student)
                  .statusCode())
          .isEqualTo(422);
    }
    assertMatches(
        "updateAccountDisplayName",
        200,
        put(
            profile,
            json.writeValueAsString(Map.of("displayName", "  Nguyễn Minh An  ")),
            student));
    assertThat(get("/api/v1/auth/me", student.token(), student.tenantId()).body())
        .contains("Nguyễn Minh An");
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp có tên\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    assertThat(
            post(
                    "/api/v1/classrooms/join",
                    json.writeValueAsString(
                        Map.of("code", classroom.path("joinCode").asString(), "classroomId", id)),
                    student.token(),
                    student.tenantId())
                .statusCode())
        .isEqualTo(200);
    HttpResponse<String> roster =
        get("/api/v1/classrooms/" + id + "/enrollments", teacher.token(), teacher.tenantId());
    assertThat(roster.statusCode()).isEqualTo(200);
    assertThat(roster.body()).contains("Nguyễn Minh An").doesNotContain(email);
    assertThat(
            json.readTree(roster.body())
                .path("data")
                .path("items")
                .get(0)
                .path("studentMaskedEmail")
                .asString())
        .isEqualTo(email.substring(0, 2) + "***" + email.substring(email.indexOf('@')));

    // Account mutations such as avatar changes must preserve the display name.
    assertThat(put("/api/v1/auth/me/avatar", "{\"mediaId\":null}", student).body())
        .contains("Nguyễn Minh An");
    assertThat(get("/api/v1/auth/me", teacher.token(), teacher.tenantId()).body())
        .doesNotContain("Nguyễn Minh An");
    HttpResponse<String> anonymous =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + profile))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"displayName\":\"Tên khác\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertMatches("updateAccountDisplayName", 401, anonymous);
  }

  @Test
  void enrollmentAndOutboxEventRollbackTogetherOnPersistenceFailure() throws Exception {
    Session teacher = session(registerTeacher("rollback-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    JsonNode classroom =
        json.readTree(
                post(
                        "/api/v1/classrooms",
                        "{\"name\":\"Lớp giao dịch\",\"subject\":\"Toán\"}",
                        teacher.token(),
                        teacher.tenantId())
                    .body())
            .path("data");
    String id = classroom.path("id").asString();
    String body =
        "{\"code\":\""
            + classroom.path("joinCode").asString()
            + "\",\"classroomId\":\""
            + id
            + "\"}";
    jdbc.execute(
        "CREATE FUNCTION platform.fail_enrollment_event() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.event_type='classroom.enrollment.created' THEN RAISE EXCEPTION 'test enrollment event failure'; END IF; RETURN NEW; END; $$");
    jdbc.execute(
        "CREATE TRIGGER fail_enrollment_event BEFORE INSERT ON platform.domain_event_outbox FOR EACH ROW EXECUTE FUNCTION platform.fail_enrollment_event()");
    try {
      HttpResponse<String> failed =
          post("/api/v1/classrooms/join", body, student.token(), student.tenantId());
      assertThat(failed.statusCode()).isEqualTo(500);
      assertThat(failed.body())
          .doesNotContain("SQL", "test enrollment event failure", "stack_trace");
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM classroom.enrollments WHERE classroom_id=?::uuid",
                  Integer.class,
                  id))
          .isZero();
    } finally {
      jdbc.execute("DROP TRIGGER fail_enrollment_event ON platform.domain_event_outbox");
      jdbc.execute("DROP FUNCTION platform.fail_enrollment_event()");
    }
    assertThat(
            post("/api/v1/classrooms/join", body, student.token(), student.tenantId()).statusCode())
        .isEqualTo(200);
  }

  private HttpResponse<String> put(String path, String body, Session session) throws Exception {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + session.token())
            .header("X-Tenant-Id", session.tenantId())
            .PUT(HttpRequest.BodyPublishers.ofString(body))
            .timeout(java.time.Duration.ofSeconds(8))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void finalJoinSchemaHasNoGuardianGate() {
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='classroom' AND table_name='join_consents'",
                Integer.class))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='classroom' AND table_name='classrooms' AND column_name='consent_required'",
                Integer.class))
        .isZero();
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
            .timeout(java.time.Duration.ofSeconds(8))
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

  @TestConfiguration(proxyBeanMethods = false)
  static class NanosecondClockConfiguration {
    @Bean
    @Primary
    Clock nanosecondClock() {
      // Exercise Linux-like precision even on platforms whose system clock only has microseconds.
      return Clock.offset(
          Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000)), Duration.ofNanos(198));
    }
  }

  private record Session(String token, String tenantId) {}
}
