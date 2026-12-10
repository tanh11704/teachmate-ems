package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.classroom.application.port.in.StudentEnrollmentUseCase;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnrollmentHistoryTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;

  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired StudentEnrollmentUseCase eligibility;
  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void preservesStintsAndYearRostersAndDeniesHistoricalAccess() throws Exception {
    Session teacher = session(registerTeacher("history-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    JsonNode classroom =
        data(
            post(
                "/api/v1/classrooms",
                "{\"name\":\"Lớp cũ\",\"subject\":\"Toán\",\"academicYear\":\"2025-2026\"}",
                teacher.token(),
                teacher.tenantId()));
    String classId = classroom.path("id").asString();
    String path = "/api/v1/classrooms/" + classId;
    String join =
        json.writeValueAsString(
            Map.of("code", classroom.path("joinCode").asString(), "classroomId", classId));
    JsonNode original =
        data(post("/api/v1/classrooms/join", join, student.token(), student.tenantId()));
    String id = original.path("id").asString();
    UUID studentId = UUID.fromString(original.path("studentId").asString());
    UUID classroomWorkspace = UUID.fromString(teacher.tenantId());
    String withdrawal = "/api/v1/classrooms/my-enrollments/" + id + "/withdraw";
    String lifecycle = path + "/enrollments/" + id;
    assertThat(
            eligibility.hasCurrentEnrollment(
                studentId, classroomWorkspace, UUID.fromString(classId)))
        .isTrue();
    assertThat(
            eligibility.hasCurrentEnrollment(
                studentId, UUID.fromString(student.tenantId()), UUID.fromString(classId)))
        .isFalse();
    com.ems.teachmate.tenancy.domain.TenantContext scope =
        new com.ems.teachmate.tenancy.domain.TenantContext(
            UUID.fromString(teacher.tenantId()), UUID.randomUUID(), "tm59-enrollment");
    assertThat(eligibility.currentEnrollments(scope, UUID.fromString(classId)))
        .extracting(com.ems.teachmate.classroom.application.query.CurrentEnrollment::studentId)
        .containsExactly(studentId);
    assertThat(
            eligibility.currentStudentsOfEnrollments(
                scope, UUID.fromString(classId), List.of(UUID.fromString(id), UUID.randomUUID())))
        .containsOnlyKeys(UUID.fromString(id));
    assertThat(
            eligibility.currentEnrollments(
                new com.ems.teachmate.tenancy.domain.TenantContext(
                    UUID.randomUUID(), scope.accountId(), "tm59-other"),
                UUID.fromString(classId)))
        .isEmpty();

    data(post(withdrawal, "", student.token(), student.tenantId()));
    assertThat(eligibility.currentEnrollments(scope, UUID.fromString(classId))).isEmpty();
    assertThat(
            eligibility.currentStudentsOfEnrollments(
                scope, UUID.fromString(classId), List.of(UUID.fromString(id))))
        .isEmpty();
    List<Map<String, Object>> first = closedPeriods(id);
    assertThat(first).hasSize(1);
    JsonNode rejoined =
        data(post("/api/v1/classrooms/join", join, student.token(), student.tenantId()));
    assertThat(rejoined.path("id")).isEqualTo(original.path("id"));
    assertThat(rejoined.path("joinedAt")).isEqualTo(original.path("joinedAt"));
    data(post(lifecycle + "/remove", "", teacher.token(), teacher.tenantId()));
    List<Map<String, Object>> closed = closedPeriods(id);
    assertThat(closed).hasSize(2).containsAll(first);
    data(post(lifecycle + "/remove", "", teacher.token(), teacher.tenantId()));
    data(post(lifecycle + "/restore", "", teacher.token(), teacher.tenantId()));
    data(post(lifecycle + "/restore", "", teacher.token(), teacher.tenantId()));
    assertThat(closedPeriods(id)).isEqualTo(closed);
    JsonNode roster =
        data(get(path + "/enrollments", teacher.token(), teacher.tenantId())).path("items").get(0);
    assertThat(roster.path("id")).isEqualTo(original.path("id"));
    assertThat(roster.path("joinedAt")).isEqualTo(original.path("joinedAt"));
    JsonNode periods = roster.path("periods");
    assertThat(periods.size()).isEqualTo(3);
    assertThat(periods.get(0).path("endStatus").asString()).isEqualTo("WITHDRAWN");
    assertThat(periods.get(1).path("endStatus").asString()).isEqualTo("REMOVED");
    assertThat(periods.get(2).path("endedAt").isNull()).isTrue();
    assertThat(periods.get(0).path("startedAt").asString())
        .isLessThanOrEqualTo(periods.get(1).path("startedAt").asString());
    assertThat(periods.get(1).path("startedAt").asString())
        .isLessThanOrEqualTo(periods.get(2).path("startedAt").asString());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from classroom.enrollment_periods where enrollment_id=?::uuid",
                Integer.class,
                id))
        .isEqualTo(3);

    JsonNode clone = data(post(path + "/clone", "{}", teacher.token(), teacher.tenantId()));
    assertThat(clone.path("academicYear").asString()).isEqualTo("2025-2026");
    String cloneId = clone.path("id").asString();
    String clonePath = "/api/v1/classrooms/" + cloneId;
    assertThat(
            data(get(clonePath + "/enrollments", teacher.token(), teacher.tenantId()))
                .path("totalItems")
                .asInt())
        .isZero();
    data(
        patch(
            clonePath,
            "{\"name\":\"Lớp mới\",\"subject\":\"Toán\",\"academicYear\":\"2026-2027\"}",
            teacher.token(),
            teacher.tenantId()));
    data(post(path + "/archive", "", teacher.token(), teacher.tenantId()));
    assertThat(eligibility.currentEnrollments(scope, UUID.fromString(classId))).isEmpty();
    JsonNode classes = data(get("/api/v1/classrooms", teacher.token(), teacher.tenantId()));
    assertThat(classes.toString()).contains("2025-2026", "2026-2027", "ARCHIVED");
    assertThat(
            data(get(path + "/enrollments", teacher.token(), teacher.tenantId()))
                .path("items")
                .get(0)
                .path("periods"))
        .isEqualTo(periods);
    assertThat(
            eligibility.hasCurrentEnrollment(
                studentId, classroomWorkspace, UUID.fromString(classId)))
        .isFalse();
    assertThat(
            eligibility.hasCurrentEnrollment(
                studentId, classroomWorkspace, UUID.fromString(cloneId)))
        .isFalse();
    JsonNode next =
        data(
            post(
                "/api/v1/classrooms/join",
                json.writeValueAsString(
                    Map.of("code", clone.path("joinCode").asString(), "classroomId", cloneId)),
                student.token(),
                student.tenantId()));
    assertThat(
            eligibility.hasCurrentEnrollment(
                studentId, classroomWorkspace, UUID.fromString(cloneId)))
        .isTrue();
    data(
        post(
            "/api/v1/classrooms/my-enrollments/" + next.path("id").asString() + "/withdraw",
            "",
            student.token(),
            student.tenantId()));
    assertThat(
            eligibility.hasCurrentEnrollment(
                studentId, classroomWorkspace, UUID.fromString(cloneId)))
        .isFalse();
    Session outsider = session(registerTeacher("outsider-" + UUID.randomUUID() + "@example.test"));
    assertThat(get(path + "/enrollments", outsider.token(), outsider.tenantId()).statusCode())
        .isIn(403, 404);
    assertThat(get(path + "/enrollments", outsider.token(), teacher.tenantId()).statusCode())
        .isEqualTo(403);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from pg_indexes where schemaname='classroom' and indexname='uq_enrollment_periods_open' and indexdef like '%WHERE (ended_at IS NULL)%'",
                Integer.class))
        .isEqualTo(1);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "insert into classroom.enrollment_periods(id,workspace_id,enrollment_id,started_at) values (?::uuid,?::uuid,?::uuid,now())",
                    UUID.randomUUID().toString(),
                    teacher.tenantId(),
                    id))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void validatesYearsAndAcceptsOptionalMetadata() throws Exception {
    Session teacher = session(registerTeacher("year-" + UUID.randomUUID() + "@example.test"));
    JsonNode created =
        data(
            post(
                "/api/v1/classrooms",
                "{\"name\":\"Lớp\",\"subject\":\"Toán\"}",
                teacher.token(),
                teacher.tenantId()));
    String path = "/api/v1/classrooms/" + created.path("id").asString();
    for (String year : List.of("2026-2028", "26-27", "abcd-efgh")) {
      String body =
          json.writeValueAsString(Map.of("name", "Lớp", "subject", "Toán", "academicYear", year));
      for (HttpResponse<String> response :
          List.of(
              post("/api/v1/classrooms", body, teacher.token(), teacher.tenantId()),
              patch(path, body, teacher.token(), teacher.tenantId()))) {
        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
            .contains("application/problem+json");
        JsonNode problem = json.readTree(response.body());
        assertThat(problem.path("code").asString())
            .isIn("CLASSROOM_ACADEMIC_YEAR_INVALID", "VALIDATION_ERROR");
        assertThat(problem.path("correlationId").asString()).isNotBlank();
        assertThat(problem.path("errors").get(0).path("field").asString())
            .isEqualTo("/academicYear");
      }
    }
    assertThat(
            data(patch(
                    path,
                    "{\"name\":\"Lớp\",\"subject\":\"Toán\",\"academicYear\":null}",
                    teacher.token(),
                    teacher.tenantId()))
                .path("academicYear")
                .isNull())
        .isTrue();
    data(
        patch(
            path,
            "{\"name\":\"Lớp\",\"subject\":\"Toán\",\"academicYear\":\"2026-2027\"}",
            teacher.token(),
            teacher.tenantId()));
    assertThat(
            data(patch(
                    path,
                    "{\"name\":\"Lớp\",\"subject\":\"Toán\"}",
                    teacher.token(),
                    teacher.tenantId()))
                .path("academicYear")
                .isNull())
        .isTrue();
  }

  @Test
  void missingOpenPeriodDoesNotRewriteClosedHistoryOrBlockWithdrawal() throws Exception {
    Session teacher = session(registerTeacher("missing-" + UUID.randomUUID() + "@example.test"));
    Session student = session(registerStudent());
    JsonNode classroom =
        data(
            post(
                "/api/v1/classrooms",
                "{\"name\":\"Lớp\",\"subject\":\"Toán\"}",
                teacher.token(),
                teacher.tenantId()));
    JsonNode enrollment =
        data(
            post(
                "/api/v1/classrooms/join",
                json.writeValueAsString(
                    Map.of(
                        "code",
                        classroom.path("joinCode").asString(),
                        "classroomId",
                        classroom.path("id").asString())),
                student.token(),
                student.tenantId()));
    String id = enrollment.path("id").asString();
    jdbc.update(
        "update classroom.enrollment_periods set ended_at=started_at,end_status='WITHDRAWN' where enrollment_id=?::uuid",
        id);
    List<Map<String, Object>> before = closedPeriods(id);
    assertThat(
            eligibility.hasCurrentEnrollment(
                UUID.fromString(enrollment.path("studentId").asString()),
                UUID.fromString(teacher.tenantId()),
                UUID.fromString(classroom.path("id").asString())))
        .isFalse();
    data(
        post(
            "/api/v1/classrooms/my-enrollments/" + id + "/withdraw",
            "",
            student.token(),
            student.tenantId()));
    assertThat(closedPeriods(id)).isEqualTo(before);
  }

  private JsonNode data(HttpResponse<String> response) throws Exception {
    assertThat(response.statusCode()).withFailMessage(response.body()).isBetween(200, 201);
    return json.readTree(response.body()).path("data");
  }

  private List<Map<String, Object>> closedPeriods(String enrollmentId) {
    return jdbc.queryForList(
        "select id,ended_at,end_status from classroom.enrollment_periods where enrollment_id=?::uuid and ended_at is not null order by started_at,id",
        enrollmentId);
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

  private record Session(String token, String tenantId) {}
}
