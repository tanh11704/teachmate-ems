package com.ems.teachmate.classroom;

import static com.ems.teachmate.support.OpenApiResponses.assertMatches;
import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.Builder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
class RosterImportTests {
  @Value("${local.server.port}")
  int port;

  @Autowired RecordingAccountMailer accountMail;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;
  private final HttpClient client = HttpClient.newHttpClient();

  private record Learner(Session session, String email, String id) {}

  private Learner learner() throws Exception {
    HttpResponse<String> response = registerStudent();
    JsonNode user = json.readTree(response.body()).path("data").path("user");
    return new Learner(
        session(response), user.path("email").asString(), user.path("id").asString());
  }

  private JsonNode classroom(Session teacher) throws Exception {
    return data(
        post(
            "/api/v1/classrooms",
            "{\"name\":\"Lớp import\",\"subject\":\"Toán\"}",
            teacher.token(),
            teacher.tenantId()));
  }

  private String path(JsonNode classroom) {
    return "/api/v1/classrooms/" + classroom.path("id").asString();
  }

  private HttpResponse<String> commit(String path, Session teacher, String... emails)
      throws Exception {
    java.util.ArrayList<Map<String, Object>> rows = new java.util.ArrayList<>();
    for (int i = 0; i < emails.length; i++)
      rows.add(Map.of("rowNumber", i + 1, "email", emails[i], "outcome", "INVITE"));
    return post(
        path + "/roster-imports",
        json.writeValueAsString(Map.of("rows", rows)),
        teacher.token(),
        teacher.tenantId());
  }

  private HttpResponse<String> preview(String path, Session teacher, String csv) throws Exception {
    return upload(path, teacher, csv.getBytes(StandardCharsets.UTF_8));
  }

  private HttpResponse<String> upload(String path, Session teacher, byte[] bytes) throws Exception {
    String boundary = "tm38-boundary";
    byte[] start =
        ("--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"roster.csv\"\r\nContent-Type: text/csv\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8);
    byte[] end = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
    byte[] body = new byte[start.length + bytes.length + end.length];
    System.arraycopy(start, 0, body, 0, start.length);
    System.arraycopy(bytes, 0, body, start.length, bytes.length);
    System.arraycopy(end, 0, body, start.length + bytes.length, end.length);
    return client.send(
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + path + "/roster-imports/preview"))
            .header("Authorization", "Bearer " + teacher.token())
            .header("X-Tenant-Id", teacher.tenantId())
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private String acceptPath(String id) {
    return "/api/v1/classrooms/my-invitations/" + id + "/accept";
  }

  private int count(String table, String classId) {
    return jdbc.queryForObject(
        "select count(*) from classroom." + table + " where classroom_id=?::uuid",
        Integer.class,
        classId);
  }

  @Test
  void previewsInvitesAcceptsAndRetriesWithoutDuplicatingPeriodsOrEvents() throws Exception {
    Session teacher = session(registerTeacher("teacher-" + UUID.randomUUID() + "@example.test"));
    Learner first = learner();
    Learner second = learner();
    JsonNode classroom = classroom(teacher);
    String path = path(classroom);
    String classId = classroom.path("id").asString();
    String csv =
        "email,name\r\n"
            + first.email().toUpperCase()
            + ",An\r\n"
            + second.email()
            + ",Bình\r\n"
            + first.email()
            + ",Trùng\r\nbad-email,Sai\r\nunknown@example.test,Không\r\n"
            + second.email()
            + ",=cmd()";
    HttpResponse<String> previewResponse = preview(path, teacher, csv);
    assertMatches("previewClassroomRosterImport", 200, previewResponse);
    JsonNode preview = data(previewResponse);
    assertThat(preview.path("summary").path("create").asInt()).isEqualTo(2);
    assertThat(preview.path("rows").get(2).path("reasonCode").asString())
        .isEqualTo("DUPLICATE_IN_FILE");
    assertThat(preview.path("rows").get(3).path("reasonCode").asString())
        .isEqualTo("EMAIL_INVALID");
    assertThat(preview.path("rows").get(4).path("reasonCode").asString())
        .isEqualTo("STUDENT_NOT_FOUND");
    assertThat(preview.path("rows").get(5).path("reasonCode").asString())
        .isEqualTo("CSV_UNSAFE_VALUE");
    assertThat(preview.path("rows").get(0).path("maskedEmail").asString())
        .doesNotContain(first.email());
    assertThat(count("invitations", classId)).isZero();
    HttpResponse<String> commitResponse = commit(path, teacher, first.email(), second.email());
    assertMatches("importClassroomRoster", 200, commitResponse);
    JsonNode report = data(commitResponse);
    assertThat(report.path("created").asInt()).isEqualTo(2);
    assertThat(count("enrollments", classId)).isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from platform.domain_event_outbox where tenant_id=?::uuid and event_type='classroom.enrollment.created'",
                Integer.class,
                teacher.tenantId()))
        .isZero();
    assertThat(data(commit(path, teacher, first.email(), second.email())).path("skipped").asInt())
        .isEqualTo(2);
    JsonNode row = report.path("rows").get(0);
    String invitationId = row.path("invitationId").asString();
    Map<String, Object> stored =
        jdbc.queryForMap(
            "select created_at,expires_at from classroom.invitations where id=?::uuid",
            invitationId);
    assertThat(
            Duration.between(
                ((java.sql.Timestamp) stored.get("created_at")).toInstant(),
                ((java.sql.Timestamp) stored.get("expires_at")).toInstant()))
        .isEqualTo(Duration.ofHours(168));
    HttpResponse<String> invitations =
        get(
            "/api/v1/classrooms/my-invitations",
            first.session().token(),
            first.session().tenantId());
    assertMatches("listMyClassroomInvitations", 200, invitations);
    assertThat(data(invitations).path("totalItems").asInt()).isEqualTo(1);
    assertThat(
            post(
                    acceptPath(invitationId),
                    "",
                    second.session().token(),
                    second.session().tenantId())
                .statusCode())
        .isEqualTo(404);
    data(post(path + "/join-code/rotate", "", teacher.token(), teacher.tenantId()));
    // Two concurrent acceptances share the class lock and the same invitation state.
    CompletableFuture<HttpResponse<String>> one =
        CompletableFuture.supplyAsync(
            () -> {
              try {
                return post(
                    acceptPath(invitationId),
                    "",
                    first.session().token(),
                    first.session().tenantId());
              } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
              }
            });
    CompletableFuture<HttpResponse<String>> two =
        CompletableFuture.supplyAsync(
            () -> {
              try {
                return post(
                    acceptPath(invitationId),
                    "",
                    first.session().token(),
                    first.session().tenantId());
              } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
              }
            });
    HttpResponse<String> accepted = one.get();
    assertMatches("acceptClassroomInvitation", 200, accepted);
    JsonNode enrollment = data(accepted);
    assertThat(data(two.get()).path("id")).isEqualTo(enrollment.path("id"));
    assertThat(count("enrollments", classId)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from classroom.enrollment_periods where enrollment_id=?::uuid and started_by=?::uuid and ended_at is null",
                Integer.class,
                enrollment.path("id").asString(),
                first.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from platform.domain_event_outbox where aggregate_id=?::uuid and event_type='classroom.enrollment.created'",
                Integer.class,
                enrollment.path("id").asString()))
        .isEqualTo(1);
    assertThat(
            data(commit(path, teacher, first.email()))
                .path("rows")
                .get(0)
                .path("reasonCode")
                .asString())
        .isEqualTo("ALREADY_ACTIVE");
  }

  @Test
  void enforcesCapacityClosureExpiryReissueAndArchive() throws Exception {
    Session teacher = session(registerTeacher("limits-" + UUID.randomUUID() + "@example.test"));
    Learner first = learner();
    Learner second = learner();
    JsonNode classroom = classroom(teacher);
    String path = path(classroom);
    String classId = classroom.path("id").asString();
    JsonNode report = data(commit(path, teacher, first.email(), second.email()));
    String id = report.path("rows").get(0).path("invitationId").asString();
    String other = report.path("rows").get(1).path("invitationId").asString();
    jdbc.update(
        "update classroom.classrooms set capacity=1,join_code_expires_at=now()-interval '1 second' where id=?::uuid",
        classId);
    HttpResponse<String> closed =
        post(acceptPath(id), "", first.session().token(), first.session().tenantId());
    assertThat(closed.statusCode()).isEqualTo(409);
    assertThat(closed.body()).contains("CLASSROOM_ADMISSION_CLOSED");
    assertThat(count("enrollments", classId)).isZero();
    jdbc.update(
        "update classroom.classrooms set join_code_expires_at=null where id=?::uuid", classId);
    data(post(acceptPath(id), "", first.session().token(), first.session().tenantId()));
    HttpResponse<String> full =
        post(acceptPath(other), "", second.session().token(), second.session().tenantId());
    assertThat(full.statusCode()).isEqualTo(409);
    assertThat(full.body()).contains("CLASSROOM_FULL");
    jdbc.update(
        "update classroom.invitations set created_at=now()-interval '169 hours',expires_at=now()-interval '1 hour' where id=?::uuid",
        other);
    HttpResponse<String> expired =
        post(acceptPath(other), "", second.session().token(), second.session().tenantId());
    assertThat(expired.statusCode()).isEqualTo(409);
    assertThat(expired.body()).contains("CLASSROOM_INVITATION_EXPIRED");
    JsonNode reissued = data(commit(path, teacher, second.email()));
    String newId = reissued.path("rows").get(0).path("invitationId").asString();
    assertThat(newId).isNotEqualTo(other);
    assertThat(reissued.path("created").asInt()).isEqualTo(1);
    data(post(path + "/archive", "", teacher.token(), teacher.tenantId()));
    assertThat(
            post(acceptPath(newId), "", second.session().token(), second.session().tenantId())
                .statusCode())
        .isEqualTo(409);
    assertThat(commit(path, teacher, second.email()).statusCode()).isEqualTo(409);
  }

  @Test
  void validatesFilesAndCurrentAuthorizationAndGenericEligibility() throws Exception {
    String teacherEmail = "security-" + UUID.randomUUID() + "@example.test";
    Session teacher = session(registerTeacher(teacherEmail));
    Session outsider = session(registerTeacher("outsider-" + UUID.randomUUID() + "@example.test"));
    Learner learner = learner();
    JsonNode classroom = classroom(teacher);
    String path = path(classroom);
    assertThat(upload(path, teacher, new byte[1048577]).statusCode()).isEqualTo(422);
    assertThat(upload(path, teacher, new byte[] {(byte) 0xc3, 0x28}).body())
        .contains("FILE_SIGNATURE_INVALID");
    assertThat(preview(path, teacher, "email\n" + "a@example.test\n".repeat(501)).body())
        .contains("CLASSROOM_IMPORT_TOO_MANY_ROWS");
    JsonNode result =
        data(
            commit(
                path,
                teacher,
                teacherEmail,
                "unknown@example.test",
                "bad-email",
                "=cmd()",
                learner.email(),
                learner.email()));
    assertThat(result.path("failed").asInt()).isEqualTo(5);
    assertThat(result.path("created").asInt()).isEqualTo(1);
    assertThat(result.path("rows").get(0).path("reasonCode").asString())
        .isEqualTo("STUDENT_NOT_FOUND");
    assertThat(
            post(path + "/roster-imports", "{\"rows\":[]}", teacher.token(), teacher.tenantId())
                .statusCode())
        .isEqualTo(422);
    assertThat(post(path + "/roster-imports", "{}", teacher.token(), null).statusCode())
        .isEqualTo(400);
    assertThat(
            post(path + "/roster-imports", "{}", outsider.token(), teacher.tenantId()).statusCode())
        .isEqualTo(403);
    assertThat(commit(path, outsider, learner.email()).statusCode()).isEqualTo(404);
    assertThat(commit(path, learner.session(), learner.email()).statusCode()).isEqualTo(403);
    HttpResponse<String> invalidRow =
        post(
            path + "/roster-imports",
            "{\"rows\":[{\"rowNumber\":1,\"email\":null}]}",
            teacher.token(),
            teacher.tenantId());
    assertThat(invalidRow.statusCode()).isEqualTo(422);
    assertThat(json.readTree(invalidRow.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/rows/0/email");
    // A token issued before suspension must not authorize a later request.
    jdbc.update(
        "update identity.memberships set status='SUSPENDED' where workspace_id=?::uuid",
        teacher.tenantId());
    assertThat(commit(path, teacher, learner.email()).statusCode()).isEqualTo(403);
  }

  @Test
  void concurrentImportsDeduplicateAndInactiveEnrollmentsAreNeverRestored() throws Exception {
    Session teacher = session(registerTeacher("concurrent-" + UUID.randomUUID() + "@example.test"));
    Learner first = learner();
    Learner second = learner();
    JsonNode classroom = classroom(teacher);
    String path = path(classroom);
    CompletableFuture<HttpResponse<String>> one =
        CompletableFuture.supplyAsync(
            () -> {
              try {
                return commit(path, teacher, first.email(), second.email());
              } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
              }
            });
    CompletableFuture<HttpResponse<String>> two =
        CompletableFuture.supplyAsync(
            () -> {
              try {
                return commit(path, teacher, first.email(), second.email());
              } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
              }
            });
    JsonNode a = data(one.get());
    JsonNode b = data(two.get());
    assertThat(a.path("created").asInt() + b.path("created").asInt()).isEqualTo(2);
    assertThat(a.path("skipped").asInt() + b.path("skipped").asInt()).isEqualTo(2);
    JsonNode report = a.path("created").asInt() > 0 ? a : b;
    JsonNode firstEnrollment =
        data(
            post(
                acceptPath(report.path("rows").get(0).path("invitationId").asString()),
                "",
                first.session().token(),
                first.session().tenantId()));
    JsonNode secondEnrollment =
        data(
            post(
                acceptPath(report.path("rows").get(1).path("invitationId").asString()),
                "",
                second.session().token(),
                second.session().tenantId()));
    data(
        post(
            path + "/enrollments/" + firstEnrollment.path("id").asString() + "/remove",
            "",
            teacher.token(),
            teacher.tenantId()));
    data(
        post(
            "/api/v1/classrooms/my-enrollments/"
                + secondEnrollment.path("id").asString()
                + "/withdraw",
            "",
            second.session().token(),
            second.session().tenantId()));
    JsonNode result = data(commit(path, teacher, first.email(), second.email()));
    assertThat(result.path("rows").get(0).path("reasonCode").asString())
        .isEqualTo("ENROLLMENT_REMOVED");
    assertThat(result.path("rows").get(1).path("reasonCode").asString())
        .isEqualTo("ALREADY_WITHDRAWN");
    assertThat(result.path("created").asInt()).isZero();
  }

  @Test
  void rechecksSuspensionAndEffectivePermissionsAtImportAndAcceptance() throws Exception {
    String email = "rbac-" + UUID.randomUUID() + "@example.test";
    Session teacher = session(registerTeacher(email));
    String teacherId =
        jdbc.queryForObject("select id from identity.accounts where email=?", UUID.class, email)
            .toString();
    Learner student = learner();
    JsonNode classroom = classroom(teacher);
    String path = path(classroom);
    jdbc.update(
        "insert into identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) values (?::uuid,?::uuid,'CLASSROOM_MANAGE','DENY')",
        teacherId,
        teacher.tenantId());
    assertThat(commit(path, teacher, student.email()).statusCode()).isEqualTo(403);
    jdbc.update(
        "delete from identity.account_permission_overrides where account_id=?::uuid", teacherId);
    jdbc.update(
        "insert into identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) values (?::uuid,?::uuid,'CLASSROOM_JOIN','DENY')",
        student.id(),
        student.session().tenantId());
    assertThat(
            data(commit(path, teacher, student.email()))
                .path("rows")
                .get(0)
                .path("reasonCode")
                .asString())
        .isEqualTo("STUDENT_NOT_FOUND");
    jdbc.update(
        "delete from identity.account_permission_overrides where account_id=?::uuid", student.id());
    String invitation =
        data(commit(path, teacher, student.email()))
            .path("rows")
            .get(0)
            .path("invitationId")
            .asString();
    jdbc.update(
        "insert into identity.memberships(id,account_id,workspace_id,role,status,created_at) values (?::uuid,?::uuid,?::uuid,'STUDENT','SUSPENDED',now())",
        UUID.randomUUID().toString(),
        student.id(),
        teacher.tenantId());
    assertThat(
            data(commit(path, teacher, student.email()))
                .path("rows")
                .get(0)
                .path("reasonCode")
                .asString())
        .isEqualTo("STUDENT_SUSPENDED");
    HttpResponse<String> suspended =
        post(acceptPath(invitation), "", student.session().token(), student.session().tenantId());
    assertThat(suspended.statusCode()).isEqualTo(403);
    assertThat(suspended.body()).contains("CLASSROOM_JOIN_FORBIDDEN");
    jdbc.update(
        "delete from identity.memberships where account_id=?::uuid and workspace_id=?::uuid",
        student.id(),
        teacher.tenantId());
    jdbc.update(
        "update identity.memberships set status='SUSPENDED' where account_id=?::uuid",
        student.id());
    assertThat(
            post(
                    acceptPath(invitation),
                    "",
                    student.session().token(),
                    student.session().tenantId())
                .statusCode())
        .isEqualTo(403);
  }

  @Test
  void outboxFailureRollsBackAcceptanceEnrollmentAndPeriod() throws Exception {
    Session teacher = session(registerTeacher("rollback-" + UUID.randomUUID() + "@example.test"));
    Learner student = learner();
    JsonNode classroom = classroom(teacher);
    String classId = classroom.path("id").asString();
    String invitation =
        data(commit(path(classroom), teacher, student.email()))
            .path("rows")
            .get(0)
            .path("invitationId")
            .asString();
    jdbc.execute(
        "CREATE FUNCTION platform.tm38_fail_event() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.event_type='classroom.enrollment.created' AND NEW.tenant_id='"
            + teacher.tenantId()
            + "'::uuid THEN RAISE EXCEPTION 'test TM38 outbox failure'; END IF; RETURN NEW; END $$");
    jdbc.execute(
        "CREATE TRIGGER tm38_fail_event BEFORE INSERT ON platform.domain_event_outbox FOR EACH ROW EXECUTE FUNCTION platform.tm38_fail_event()");
    try {
      assertThat(
              post(
                      acceptPath(invitation),
                      "",
                      student.session().token(),
                      student.session().tenantId())
                  .statusCode())
          .isEqualTo(500);
      assertThat(count("enrollments", classId)).isZero();
      assertThat(
              jdbc.queryForObject(
                  "select accepted_at is null from classroom.invitations where id=?::uuid",
                  Boolean.class,
                  invitation))
          .isTrue();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from classroom.enrollment_periods where workspace_id=?::uuid",
                  Integer.class,
                  teacher.tenantId()))
          .isZero();
    } finally {
      jdbc.execute("DROP TRIGGER tm38_fail_event ON platform.domain_event_outbox");
      jdbc.execute("DROP FUNCTION platform.tm38_fail_event()");
    }
    data(post(acceptPath(invitation), "", student.session().token(), student.session().tenantId()));
  }

  @Test
  void rechecksArchiveAfterWaitingForTheClassLock() throws Exception {
    Session teacher =
        session(registerTeacher("archive-race-" + UUID.randomUUID() + "@example.test"));
    Learner student = learner();
    JsonNode classroom = classroom(teacher);
    String classId = classroom.path("id").asString();
    CompletableFuture<HttpResponse<String>> importing;
    try (java.sql.Connection held =
        java.util.Objects.requireNonNull(jdbc.getDataSource()).getConnection()) {
      held.setAutoCommit(false);
      try (java.sql.PreparedStatement lock =
          held.prepareStatement(
              "select id from classroom.classrooms where id=?::uuid for update")) {
        lock.setString(1, classId);
        lock.executeQuery().close();
      }
      importing =
          CompletableFuture.supplyAsync(
              () -> {
                try {
                  return commit(path(classroom), teacher, student.email());
                } catch (Exception e) {
                  throw new java.util.concurrent.CompletionException(e);
                }
              });
      long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
      boolean waiting = false;
      while (System.nanoTime() < deadline) {
        waiting =
            Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "select exists(select 1 from pg_stat_activity where datname=current_database() and wait_event_type='Lock' and query like '%classrooms%')",
                    Boolean.class));
        if (waiting) break;
        Thread.sleep(20);
      }
      assertThat(waiting).as("import is waiting after the pre-lock authorization lookup").isTrue();
      try (java.sql.PreparedStatement archive =
          held.prepareStatement(
              "update classroom.classrooms set status='ARCHIVED', archived_at=now() where id=?::uuid")) {
        archive.setString(1, classId);
        archive.executeUpdate();
      }
      held.commit();
    }
    HttpResponse<String> result = importing.get();
    assertThat(result.statusCode()).isEqualTo(409);
    assertThat(result.body()).contains("CLASSROOM_ARCHIVED");
    assertThat(count("invitations", classId)).isZero();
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
