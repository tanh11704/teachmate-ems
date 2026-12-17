package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.support.RecordingAccountMailer;
import com.ems.teachmate.support.TestAccounts;
import com.ems.teachmate.support.TestConcepts;
import java.net.URI;
import java.net.http.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.*;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AssessmentAssignmentApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired ObjectMapper json;
  @Autowired RecordingAccountMailer accountMail;
  private final Map<String, Integer> questionVersions = new HashMap<>();
  @Autowired JdbcTemplate jdbc;
  @Autowired Clock clock;

  @Autowired
  com.ems.teachmate.assessment.application.port.out.AssessmentAssignmentStore assignmentStore;

  @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
  private final HttpClient client = HttpClient.newHttpClient();
  private static final String POLICY =
      """
      {"durationSeconds":3600,"maxAttempts":2,"feedbackReleaseMode":"AFTER_WINDOW_CLOSE",
      "feedbackDetailLevel":"SCORE_AND_CORRECTNESS",
      "shuffleQuestions":true,"shuffleAnswers":false,"opensAt":"2099-10-17T08:00:00+07:00",
      "closesAt":"2099-10-17T10:00:00+07:00","reconnectGraceSeconds":60}
      """;

  private String assessment(Session teacher, String type) throws Exception {
    String path = "/api/v1/assessments/" + UUID.randomUUID();
    assertThat(
            request(
                    "PUT",
                    path,
                    "{\"title\":\"Đề Toán\",\"type\":\"%s\",\"expectedVersion\":0,\"policy\":"
                            .formatted(type)
                        + POLICY
                        + "}",
                    teacher)
                .statusCode())
        .isEqualTo(201);
    return path + "/items";
  }

  private String readyQuestion(Session teacher, String conceptId) throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/questions",
            """
 {"content":"Tính 1+1", "type":"SHORT_ANSWER", "answerItems":[], "shortAnswer":"2", "shortAnswerMaxLength":4,
 "subject":"Toán", "expectedTimeSeconds":60, "cognitiveLevel":"NHAN_BIET",  "visibility":"PRIVATE", "concepts":[],"conceptIds":["%s"]}
 """
                .formatted(conceptId),
            teacher);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    String id = data(response).path("id").asString();
    HttpResponse<String> transitioned =
        request(
            "POST",
            "/api/v1/questions/" + id + "/lifecycle-transitions",
            "{\"targetLifecycle\":\"READY\",\"expectedVersion\":1}",
            teacher);
    assertThat(transitioned.statusCode()).as(transitioned.body()).isEqualTo(200);
    questionVersions.put(id, 2);
    return id;
  }

  private String item(String id, String points) {
    return "{\"questionId\":\""
        + id
        + "\",\"questionVersion\":"
        + questionVersions.getOrDefault(id, 1)
        + ",\"points\":"
        + points
        + "}";
  }

  private String body(int version, String... items) {
    return "{\"expectedItemsVersion\":" + version + ",\"items\":[" + String.join(",", items) + "]}";
  }

  private String publishBody(int policy, int items) {
    return "{\"expectedPolicyVersion\":" + policy + ",\"expectedItemsVersion\":" + items + "}";
  }

  private String readyAssessment(Session teacher) throws Exception {
    return readyAssessment(teacher, "QUIZ", readyQuestion(teacher, concept(teacher, "Phép cộng")));
  }

  private String readyAssessment(Session teacher, String type, String... questions)
      throws Exception {
    String path = assessment(teacher, type);
    String[] items = Arrays.stream(questions).map(q -> item(q, "2")).toArray(String[]::new);
    HttpResponse<String> saved = request("PUT", path, body(0, items), teacher);
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    return path.substring(0, path.length() - 6);
  }

  private String concept(Session teacher, String name) {
    return TestConcepts.concept(jdbc, UUID.fromString(teacher.tenant()), name, "ACTIVE").toString();
  }

  private JsonNode data(HttpResponse<String> response) {
    return json.readTree(response.body()).path("data");
  }

  private Session register(String intent) throws Exception {
    HttpResponse<String> response =
        TestAccounts.registerVerified(
            client,
            port,
            accountMail,
            "composition-" + UUID.randomUUID() + "@example.test",
            "long-test-password-123",
            intent);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    JsonNode session = data(response);
    return new Session(
        session.path("accessToken").asString(),
        session.path("user").path("memberships").get(0).path("workspaceId").asString());
  }

  private HttpResponse<String> request(String method, String path, String body, Session session)
      throws Exception {
    return client.send(build(method, path, body, session), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest build(String method, String path, String body, Session session) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (session != null) {
      builder.header("Authorization", "Bearer " + session.token());
      if (session.tenant() != null) builder.header("X-Tenant-Id", session.tenant());
    }
    return builder.build();
  }

  private record Session(String token, String tenant) {}

  @Autowired com.ems.teachmate.assessment.application.port.in.AssignmentEligibility eligibility;

  private JsonNode classroom(Session teacher) throws Exception {
    HttpResponse<String> r =
        request(
            "POST",
            "/api/v1/classrooms",
            json.writeValueAsString(Map.of("name", "Lớp giao bài", "subject", "Toán")),
            teacher);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
    return data(r);
  }

  private JsonNode join(Session student, JsonNode classroom) throws Exception {
    HttpResponse<String> r =
        request(
            "POST",
            "/api/v1/classrooms/join",
            json.writeValueAsString(
                Map.of(
                    "code",
                    classroom.path("joinCode").asString(),
                    "classroomId",
                    classroom.path("id").asString())),
            student);
    assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
    return data(r);
  }

  private String assignedBody(
      String publication, JsonNode classroom, String target, List<String> ids) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("publicationId", publication);
    body.put("classroomId", classroom.path("id").asString());
    body.put("targetType", target);
    body.put("enrollmentIds", ids);
    body.put("opensAt", "2099-10-17T01:00:00Z");
    body.put("closesAt", "2099-10-17T03:00:00Z");
    return json.writeValueAsString(body);
  }

  @Test
  void snapshotsReplayDuplicatesEligibilityAndSupplementaryWithoutDiagnostic() throws Exception {
    Session teacher = register("TEACHING"),
        student = register("LEARNING"),
        late = register("LEARNING"),
        removed = register("LEARNING");
    JsonNode classroom = classroom(teacher),
        enrollment = join(student, classroom),
        gone = join(removed, classroom);
    String classPath = "/api/v1/classrooms/" + classroom.path("id").asString();
    assertThat(
            request(
                    "POST",
                    classPath + "/enrollments/" + gone.path("id").asString() + "/remove",
                    "",
                    teacher)
                .statusCode())
        .isEqualTo(200);
    String diagnosticPath = readyAssessment(teacher);
    assertThat(
            request(
                    "PUT",
                    diagnosticPath,
                    json.writeValueAsString(
                        Map.of(
                            "title",
                            "Chẩn đoán tùy chọn",
                            "type",
                            "DIAGNOSTIC",
                            "expectedVersion",
                            1,
                            "policy",
                            json.readTree(POLICY))),
                    teacher)
                .statusCode())
        .isEqualTo(200);
    assertThat(
            request(
                    "PUT",
                    diagnosticPath + "/publications/" + UUID.randomUUID(),
                    publishBody(2, 1),
                    teacher)
                .statusCode())
        .isEqualTo(201);
    String taughtConcept = concept(teacher, "Phép cộng");
    String path = readyAssessment(teacher, "QUIZ", readyQuestion(teacher, taughtConcept)),
        publication = UUID.randomUUID().toString();
    assertThat(
            request("PUT", path + "/publications/" + publication, publishBody(1, 1), teacher)
                .statusCode())
        .isEqualTo(201);
    UUID assignment = UUID.randomUUID();
    String url = path + "/assignments/" + assignment,
        body = assignedBody(publication, classroom, "CLASSROOM", List.of());
    HttpResponse<String> first = request("PUT", url, body, teacher);
    assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
    assertThat(data(first).path("recipientCount").asInt()).isEqualTo(1);
    assertUniqueConstraintFallback(teacher, UUID.fromString(data(first).path("id").asString()));

    assertThat(data(first).path("recipients").toString())
        .doesNotContain(gone.path("id").asString());

    HttpResponse<String> classDuplicate =
        request("PUT", path + "/assignments/" + UUID.randomUUID(), body, teacher);
    assertProblem(classDuplicate, 409, "ASSIGNMENT_DUPLICATE_RECIPIENT", "/classroomId");
    assertThat(json.readTree(classDuplicate.body()).path("duplicateEnrollmentIds").toString())
        .contains(enrollment.path("id").asString())
        .doesNotContain(gone.path("id").asString());
    assertProblem(
        request(
            "PUT",
            path + "/assignments/" + UUID.randomUUID(),
            assignedBody(
                publication, classroom, "STUDENTS", List.of(enrollment.path("id").asString())),
            teacher),
        409,
        "ASSIGNMENT_DUPLICATE_RECIPIENT",
        "/enrollmentIds/0");
    assertProblem(
        request(
            "PUT",
            path + "/assignments/" + UUID.randomUUID(),
            assignedBody(
                publication, classroom, "GROUP", List.of(enrollment.path("id").asString())),
            teacher),
        422,
        "ASSIGNMENT_GROUP_LABEL_INVALID",
        "/groupLabel");
    assertThat(
            request(
                    "POST",
                    classPath + "/enrollments/" + gone.path("id").asString() + "/restore",
                    "",
                    teacher)
                .statusCode())
        .isEqualTo(200);
    assertThat(data(request("GET", url, null, teacher)).path("lateJoinerEnrollmentIds").toString())
        .contains(gone.path("id").asString());

    assertThat(data(request("PUT", url, body, teacher))).isEqualTo(data(first));
    String newer = UUID.randomUUID().toString();
    HttpResponse<String> edited =
        request(
            "PUT",
            path,
            json.writeValueAsString(
                Map.of(
                    "title",
                    "Đề cập nhật",
                    "type",
                    "QUIZ",
                    "expectedVersion",
                    1,
                    "policy",
                    json.readTree(POLICY))),
            teacher);
    assertThat(edited.statusCode()).as(edited.body()).isEqualTo(200);
    assertThat(
            request("PUT", path + "/publications/" + newer, publishBody(2, 1), teacher)
                .statusCode())
        .isEqualTo(201);
    assertProblem(
        request(
            "PUT",
            path + "/assignments/" + UUID.randomUUID(),
            body.replace(publication, newer),
            teacher),
        409,
        "ASSIGNMENT_DUPLICATE_RECIPIENT",
        "/classroomId");
    assertProblem(
        request("PUT", url, body.replace("CLASSROOM", "STUDENTS"), teacher),
        409,
        "ASSIGNMENT_CONFLICT",
        null);
    assertProblem(
        request("PUT", path + "/assignments/" + UUID.randomUUID(), body, teacher),
        409,
        "ASSIGNMENT_DUPLICATE_RECIPIENT",
        "/classroomId");
    UUID studentId = UUID.fromString(enrollment.path("studentId").asString());
    assertThat(
            request(
                    "POST",
                    "/api/v1/classrooms/my-enrollments/"
                        + enrollment.path("id").asString()
                        + "/withdraw",
                    "",
                    student)
                .statusCode())
        .isEqualTo(200);
    assertThat(eligibility.check(studentId, assignment, java.time.Instant.now()).reason().name())
        .isEqualTo("ENROLLMENT_INACTIVE");
    join(student, classroom);
    assertThat(eligibility.check(studentId, assignment, java.time.Instant.now()).eligible())
        .isTrue();

    assertThat(eligibility.check(studentId, assignment, java.time.Instant.now()).eligible())
        .isTrue();
    request(
        "POST",
        classPath + "/enrollments/" + enrollment.path("id").asString() + "/remove",
        "",
        teacher);
    assertThat(eligibility.check(studentId, assignment, java.time.Instant.now()).reason().name())
        .isEqualTo("ENROLLMENT_INACTIVE");
    request(
        "POST",
        classPath + "/enrollments/" + enrollment.path("id").asString() + "/restore",
        "",
        teacher);
    assertThat(eligibility.check(studentId, assignment, java.time.Instant.now()).eligible())
        .isTrue();
    JsonNode lateEnrollment = join(late, classroom);
    assertThat(data(request("GET", url, null, teacher)).path("lateJoinerEnrollmentIds").toString())
        .contains(lateEnrollment.path("id").asString());
    assertThat(
            eligibility
                .check(
                    UUID.fromString(lateEnrollment.path("studentId").asString()),
                    assignment,
                    java.time.Instant.now())
                .reason()
                .name())
        .isEqualTo("NOT_RECIPIENT");
    Map<String, Object> supplementary =
        json.readValue(
            assignedBody(
                publication, classroom, "STUDENTS", List.of(lateEnrollment.path("id").asString())),
            new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
    supplementary.put("kind", "SUPPLEMENTARY");
    supplementary.put("conceptsConfirmed", true);
    supplementary.put("conceptIds", List.of(taughtConcept));
    HttpResponse<String> extra =
        request(
            "PUT",
            path + "/assignments/" + UUID.randomUUID(),
            json.writeValueAsString(supplementary),
            teacher);
    assertThat(extra.statusCode()).as(extra.body()).isEqualTo(201);
    String teacherAccountId =
        jdbc.queryForObject(
            "select account_id::text from identity.memberships where workspace_id=?::uuid",
            String.class,
            teacher.tenant());
    assertThat(data(extra).path("conceptsConfirmedBy").asString()).isEqualTo(teacherAccountId);
    assertThat(data(extra).path("conceptsConfirmedAt").asString()).isNotBlank();
    assertThat(data(extra).path("conceptIds"))
        .isEqualTo(json.readTree(json.writeValueAsString(supplementary.get("conceptIds"))));
    String extraId = data(extra).path("id").asString();
    assertThat(
            jdbc.queryForList(
                "select concept_id::text from assessment.assessment_assignment_concepts where workspace_id=?::uuid and assignment_id=?::uuid order by position",
                String.class,
                teacher.tenant(),
                extraId))
        .isEqualTo(supplementary.get("conceptIds"));
    assertThat(
            jdbc.queryForObject(
                "select concepts_confirmed_by::text from assessment.assessment_assignments where workspace_id=?::uuid and id=?::uuid",
                String.class,
                teacher.tenant(),
                extraId))
        .isEqualTo(teacherAccountId);
    assertThat(
            jdbc.queryForObject(
                    "select concepts_confirmed_at from assessment.assessment_assignments where workspace_id=?::uuid and id=?::uuid",
                    java.sql.Timestamp.class,
                    teacher.tenant(),
                    extraId)
                .toInstant())
        .isEqualTo(java.time.Instant.parse(data(extra).path("conceptsConfirmedAt").asString()));
    assertThat(data(request("GET", url, null, teacher)).path("lateJoinerEnrollmentIds").toString())
        .doesNotContain(lateEnrollment.path("id").asString())
        .contains(gone.path("id").asString());
    JsonNode listed = data(request("GET", path + "/assignments", null, teacher));
    for (JsonNode row : listed)
      if (row.path("id").asString().equals(assignment.toString()))
        assertThat(row.path("lateJoinerEnrollmentIds").toString())
            .doesNotContain(lateEnrollment.path("id").asString());

    String payload =
        jdbc.queryForObject(
            "select payload::text from platform.domain_event_outbox where event_type='assessment.assigned' and aggregate_id=?::uuid limit 1",
            String.class,
            path.split("/")[4]);
    assertThat(payload).doesNotContain("studentId", "enrollmentId", "email", "displayName");

    assertThat(
            jdbc.queryForObject(
                "select count(*) from assessment.assessments where workspace_id=?::uuid and type='DIAGNOSTIC'",
                Integer.class,
                teacher.tenant()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assessment.assessment_assignments where workspace_id=?::uuid and assessment_id=?::uuid",
                Integer.class,
                teacher.tenant(),
                diagnosticPath.split("/")[4]))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from platform.domain_event_outbox where event_type='assessment.assigned' and tenant_id=?::uuid",
                Integer.class,
                teacher.tenant()))
        .isEqualTo(2);
    for (String table :
        List.of(
            "assessment_assignments",
            "assessment_assignment_recipients",
            "assessment_assignment_concepts")) {
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "update assessment."
                          + table
                          + " set workspace_id=workspace_id where workspace_id=?::uuid",
                      teacher.tenant()))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "delete from assessment." + table + " where workspace_id=?::uuid",
                      teacher.tenant()))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
  }

  @Test
  void validatesTargetsWindowsTenantAndConcurrentDuplicate() throws Exception {
    Session teacher = register("TEACHING"),
        student = register("LEARNING"),
        outsider = register("TEACHING");
    JsonNode classroom = classroom(teacher), enrollment = join(student, classroom);
    String path = readyAssessment(teacher), publication = UUID.randomUUID().toString();
    request("PUT", path + "/publications/" + publication, publishBody(1, 1), teacher);
    String base =
        assignedBody(publication, classroom, "GROUP", List.of(enrollment.path("id").asString()));
    String url = path + "/assignments/" + UUID.randomUUID();
    HttpResponse<String> noLabel = request("PUT", url, base, teacher);
    assertThat(noLabel.statusCode()).as(noLabel.body()).isEqualTo(422);
    assertThat(json.readTree(noLabel.body()).path("errors").get(0).path("field").asString())
        .isEqualTo("/groupLabel");
    assertThat(request("PUT", url, base.replace("03:00:00Z", "04:00:00Z"), teacher).statusCode())
        .isEqualTo(422);
    assertThat(
            request(
                    "PUT",
                    url,
                    base.replace(enrollment.path("id").asString(), UUID.randomUUID().toString()),
                    teacher)
                .statusCode())
        .isEqualTo(422);
    assertThat(request("PUT", url, base, outsider).statusCode()).isEqualTo(404);
    assertThat(request("GET", path + "/assignments", null, student).statusCode()).isEqualTo(403);
    assertThat(
            request("GET", path + "/assignments", null, new Session(teacher.token(), null))
                .statusCode())
        .isEqualTo(400);
    String valid = base.substring(0, base.length() - 1) + ",\"groupLabel\":\"Nhóm A\"}";
    CompletableFuture<HttpResponse<String>> a =
        client.sendAsync(build("PUT", url, valid, teacher), HttpResponse.BodyHandlers.ofString());
    CompletableFuture<HttpResponse<String>> b =
        client.sendAsync(
            build("PUT", path + "/assignments/" + UUID.randomUUID(), valid, teacher),
            HttpResponse.BodyHandlers.ofString());
    assertThat(List.of(a.get().statusCode(), b.get().statusCode()))
        .containsExactlyInAnyOrder(201, 409);
    assertProblem(
        a.get().statusCode() == 409 ? a.get() : b.get(),
        409,
        "ASSIGNMENT_DUPLICATE_RECIPIENT",
        "/enrollmentIds/0");
  }

  @Test
  void requiresEffectivePermissionsAndReviewerCanRead() throws Exception {
    Session teacher = register("TEACHING"), student = register("LEARNING");
    JsonNode classroom = classroom(teacher), enrollment = join(student, classroom);
    String path = readyAssessment(teacher), publication = UUID.randomUUID().toString();
    request("PUT", path + "/publications/" + publication, publishBody(1, 1), teacher);
    String url = path + "/assignments/" + UUID.randomUUID(),
        body =
            assignedBody(
                publication, classroom, "STUDENTS", List.of(enrollment.path("id").asString()));
    for (String permission : List.of("ASSESSMENT_MANAGE", "CLASSROOM_MANAGE")) {
      jdbc.update(
          "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) SELECT account_id,workspace_id,?,'DENY' FROM identity.memberships WHERE workspace_id=?::uuid",
          permission,
          teacher.tenant());
      assertThat(request("PUT", url, body, teacher).statusCode()).isEqualTo(403);
      jdbc.update(
          "DELETE FROM identity.account_permission_overrides WHERE workspace_id=?::uuid",
          teacher.tenant());
    }
    assertThat(request("PUT", url, body, teacher).statusCode()).isEqualTo(201);
    jdbc.update(
        "UPDATE identity.memberships SET role='REVIEWER' WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("GET", path + "/assignments", null, teacher).statusCode()).isEqualTo(200);
    assertThat(request("GET", url, null, teacher).statusCode()).isEqualTo(200);
    assertThat(request("PUT", url, body, teacher).statusCode()).isEqualTo(403);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("GET", url, null, teacher).statusCode()).isEqualTo(403);
  }

  @Test
  void rejectsEmptyArchivedMissingPublicationAndInvalidSupplementary() throws Exception {
    Session teacher = register("TEACHING"), student = register("LEARNING");
    JsonNode classroom = classroom(teacher);
    String path = readyAssessment(teacher),
        publication = UUID.randomUUID().toString(),
        url = path + "/assignments/" + UUID.randomUUID();
    String body = assignedBody(publication, classroom, "CLASSROOM", List.of());
    assertThat(request("PUT", url, body, teacher).statusCode()).isEqualTo(404);
    request("PUT", path + "/publications/" + publication, publishBody(1, 1), teacher);
    assertThat(request("PUT", url, body, teacher).statusCode()).isEqualTo(422);
    JsonNode enrollment = join(student, classroom);
    String individual =
        assignedBody(publication, classroom, "STUDENTS", List.of(enrollment.path("id").asString()));
    Map<String, Object> extra =
        json.readValue(
            individual, new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
    extra.put("kind", "SUPPLEMENTARY");
    assertThat(request("PUT", url, json.writeValueAsString(extra), teacher).statusCode())
        .isEqualTo(422);
    extra.put("conceptsConfirmed", true);
    extra.put("conceptIds", List.of(UUID.randomUUID().toString()));
    HttpResponse<String> unknown = request("PUT", url, json.writeValueAsString(extra), teacher);
    assertThat(unknown.statusCode()).isEqualTo(422);
    assertThat(json.readTree(unknown.body()).path("code").asString())
        .isEqualTo("ASSIGNMENT_CONCEPT_NOT_FOUND");
    String foreign = readyAssessment(teacher), foreignPublication = UUID.randomUUID().toString();
    request("PUT", foreign + "/publications/" + foreignPublication, publishBody(1, 1), teacher);
    assertThat(
            request("PUT", url, body.replace(publication, foreignPublication), teacher)
                .statusCode())
        .isEqualTo(404);
    request(
        "POST", "/api/v1/classrooms/" + classroom.path("id").asString() + "/archive", "", teacher);
    HttpResponse<String> archived = request("PUT", url, individual, teacher);
    assertThat(archived.statusCode()).as(archived.body()).isEqualTo(409);
    assertThat(json.readTree(archived.body()).path("code").asString())
        .isEqualTo("ASSIGNMENT_CLASSROOM_ARCHIVED");
  }

  private void assertProblem(
      HttpResponse<String> response, int status, String code, String pointer) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.path("code").asString()).isEqualTo(code);
    if (pointer != null) {
      assertThat(problem.path("errors").isArray()).isTrue();
      List<String> pointers = new ArrayList<>();
      for (JsonNode violation : problem.path("errors"))
        pointers.add(violation.path("field").asString());
      assertThat(pointers).contains(pointer);
    }
  }

  @Test
  void rejectsWindowBoundariesForeignInactiveEnrollmentsAndForgedTenant() throws Exception {
    Session teacher = register("TEACHING"),
        other = register("TEACHING"),
        student = register("LEARNING"),
        foreignStudent = register("LEARNING");
    JsonNode classroom = classroom(teacher),
        otherClass = classroom(teacher),
        foreignClass = classroom(other);
    JsonNode enrollment = join(student, classroom),
        otherEnrollment = join(student, otherClass),
        foreignEnrollment = join(foreignStudent, foreignClass);
    String path = readyAssessment(teacher), publication = UUID.randomUUID().toString();
    assertThat(
            request("PUT", path + "/publications/" + publication, publishBody(1, 1), teacher)
                .statusCode())
        .isEqualTo(201);
    String url = path + "/assignments/" + UUID.randomUUID();
    String body =
        assignedBody(publication, classroom, "STUDENTS", List.of(enrollment.path("id").asString()));
    assertProblem(
        request("PUT", url, body.replace("01:00:00Z", "00:59:59Z"), teacher),
        422,
        "ASSIGNMENT_WINDOW_INVALID",
        "/opensAt");
    assertProblem(
        request("PUT", url, body.replace("03:00:00Z", "04:00:00Z"), teacher),
        422,
        "ASSIGNMENT_WINDOW_INVALID",
        "/closesAt");
    assertProblem(
        request("PUT", url, body.replace("03:00:00Z", "01:00:00Z"), teacher),
        422,
        "ASSIGNMENT_WINDOW_INVALID",
        "/closesAt");
    assertProblem(
        request("PUT", url, body.replace("2099-10-17T03:00:00Z", "2020-01-01T00:00:00Z"), teacher),
        422,
        "ASSIGNMENT_WINDOW_INVALID",
        "/closesAt");
    for (String invalid :
        List.of(otherEnrollment.path("id").asString(), foreignEnrollment.path("id").asString())) {
      assertProblem(
          request("PUT", url, body.replace(enrollment.path("id").asString(), invalid), teacher),
          422,
          "ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE",
          "/enrollmentIds/0");
      Map<String, Object> group =
          json.readValue(
              body.replace(enrollment.path("id").asString(), invalid),
              new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
      group.put("targetType", "GROUP");
      group.put("groupLabel", "Nhóm kiểm tra");
      assertProblem(
          request("PUT", url, json.writeValueAsString(group), teacher),
          422,
          "ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE",
          "/enrollmentIds/0");
    }
    request(
        "POST",
        "/api/v1/classrooms/"
            + classroom.path("id").asString()
            + "/enrollments/"
            + enrollment.path("id").asString()
            + "/remove",
        "",
        teacher);
    assertProblem(
        request("PUT", url, body, teacher),
        422,
        "ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE",
        "/enrollmentIds/0");
    Map<String, Object> removedGroup =
        json.readValue(body, new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
    removedGroup.put("targetType", "GROUP");
    removedGroup.put("groupLabel", "Nhóm đã rời");
    assertProblem(
        request("PUT", url, json.writeValueAsString(removedGroup), teacher),
        422,
        "ASSIGNMENT_RECIPIENT_NOT_ELIGIBLE",
        "/enrollmentIds/0");
    assertProblem(
        request(
            "PUT",
            url,
            body.replace(classroom.path("id").asString(), foreignClass.path("id").asString()),
            teacher),
        404,
        "ASSIGNMENT_CLASSROOM_NOT_FOUND",
        "/classroomId");
    assertProblem(
        request("PUT", url, body, new Session(teacher.token(), other.tenant())),
        403,
        "CROSS_TENANT_ACCESS_DENIED",
        null);

    Map<String, Object> supplementary =
        json.readValue(
            assignedBody(publication, otherClass, "CLASSROOM", List.of()),
            new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
    supplementary.put("kind", "SUPPLEMENTARY");
    supplementary.put("conceptsConfirmed", true);
    supplementary.put(
        "conceptIds",
        List.of(
            TestConcepts.concept(jdbc, UUID.fromString(teacher.tenant()), "scope", "ACTIVE")
                .toString()));
    assertProblem(
        request("PUT", url, json.writeValueAsString(supplementary), teacher),
        422,
        "ASSIGNMENT_TARGET_INVALID",
        "/targetType");
    supplementary.put("targetType", "STUDENTS");
    supplementary.put("enrollmentIds", List.of(otherEnrollment.path("id").asString()));
    supplementary.put("conceptIds", List.of());
    assertProblem(
        request("PUT", url, json.writeValueAsString(supplementary), teacher),
        422,
        "ASSIGNMENT_CONCEPTS_REQUIRED",
        "/conceptIds");
  }

  @Test
  void supplementaryScopeUsesPinnedCoverageAndPreservesConfirmedOrderAndReplay() throws Exception {
    Session teacher = register("TEACHING"), student = register("LEARNING");
    JsonNode classroom = classroom(teacher), enrollment = join(student, classroom);
    String covered = concept(teacher, "Hàm số bậc nhất");
    String untestedFirst = concept(teacher, "Phương trình bậc hai");
    String untestedLast = concept(teacher, "Hệ phương trình");
    String outOfScope = concept(teacher, "Xác suất");
    String pinnedQuestion = readyQuestion(teacher, covered);
    String path =
        readyAssessment(teacher, "QUIZ", pinnedQuestion, readyQuestion(teacher, outOfScope));
    String publication = publish(teacher, path);
    HttpResponse<String> remapped =
        request(
            "PATCH",
            "/api/v1/questions/" + pinnedQuestion,
            """
        {"expectedVersion":2,"content":"Tính 1+1","type":"SHORT_ANSWER","answerItems":[],
        "shortAnswer":"2","shortAnswerMaxLength":4,"subject":"Toán","expectedTimeSeconds":60,
        "cognitiveLevel":"NHAN_BIET","visibility":"PRIVATE","concepts":[],"conceptIds":["%s"]}
        """
                .formatted(outOfScope),
            teacher);
    assertThat(remapped.statusCode()).as(remapped.body()).isEqualTo(200);
    assertThat(data(remapped).path("version").asInt()).isEqualTo(3);
    String url = path + "/assignments/" + UUID.randomUUID();
    List<String> scope = List.of(untestedFirst, covered, untestedLast);
    String body = supplementaryBody(publication, classroom, enrollment, scope, true);

    Instant before = clock.instant().truncatedTo(ChronoUnit.MICROS);
    HttpResponse<String> created = request("PUT", url, body, teacher);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    JsonNode assignment = data(created);
    Instant confirmedAt = Instant.parse(assignment.path("conceptsConfirmedAt").asString());
    assertThat(confirmedAt).isBetween(before, clock.instant());
    UUID teacherId =
        jdbc.queryForObject(
            "select account_id from identity.memberships where workspace_id=?::uuid",
            UUID.class,
            teacher.tenant());
    assertThat(assignment.path("conceptsConfirmedBy").asString()).isEqualTo(teacherId.toString());
    String scopeUrl = url + "/diagnostic-scope";
    HttpResponse<String> response = request("GET", scopeUrl, null, teacher);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(response.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/json");
    JsonNode result = data(response);
    assertThat(result.path("assignmentId")).isEqualTo(assignment.path("id"));
    assertThat(result.path("assessmentId")).isEqualTo(assignment.path("assessmentId"));
    assertThat(result.path("publicationId").asString()).isEqualTo(publication);
    assertThat(result.path("classroomId")).isEqualTo(classroom.path("id"));
    assertThat(result.path("conceptsConfirmedBy"))
        .isEqualTo(assignment.path("conceptsConfirmedBy"));
    assertThat(result.path("conceptsConfirmedAt"))
        .isEqualTo(assignment.path("conceptsConfirmedAt"));
    assertThat(result.path("recipientCount").asInt()).isEqualTo(1);
    assertThat(result.path("questionCount").asInt()).isEqualTo(2);
    assertThat(result.path("outOfScopeQuestionCount").asInt()).isEqualTo(1);
    assertThat(result.path("uncoveredConceptIds"))
        .isEqualTo(json.valueToTree(List.of(untestedFirst, untestedLast)));
    assertThat(result.path("concepts"))
        .extracting(row -> row.path("conceptId").asString())
        .containsExactlyElementsOf(scope);
    assertThat(result.path("concepts"))
        .allSatisfy(row -> assertThat(row.path("questionCount").isIntegralNumber()).isTrue());
    assertThat(result.path("concepts"))
        .extracting(row -> row.path("questionCount").asInt())
        .containsExactly(0, 1, 0);
    JsonNode label = result.path("concepts").get(1);
    assertThat(label.path("name").asString()).isEqualTo("Hàm số bậc nhất");
    assertThat(label.path("subjectName").asString()).startsWith("Toán ");
    assertThat(label.path("chapterName").asString()).isEqualTo("Chương");
    assertThat(label.path("lessonName").asString()).isEqualTo("Bài");
    assertThat(result.toString())
        .doesNotContain("studentId", "email", "baseline", "score", "maturity");

    deny(teacher, "CONTENT_READ");
    HttpResponse<String> replay = request("PUT", url, body, teacher);
    assertThat(replay.statusCode()).as(replay.body()).isEqualTo(200);
    assertThat(data(replay)).isEqualTo(assignment);
    assertThat(assignmentEventCount(teacher)).isEqualTo(1);
    HttpResponse<String> withoutLabels = request("GET", scopeUrl, null, teacher);
    assertThat(withoutLabels.statusCode()).as(withoutLabels.body()).isEqualTo(200);
    JsonNode redacted = data(withoutLabels).path("concepts").get(1);
    assertThat(redacted.path("conceptId").asString()).isEqualTo(covered);
    assertThat(redacted.path("questionCount").asInt()).isEqualTo(1);
    for (String key : List.of("name", "subjectName", "chapterName", "lessonName"))
      assertThat(redacted.path(key).isNull()).as(key).isTrue();
  }

  @Test
  void supplementaryQuizRejectsMissingConfirmationOrZeroOverlapWithoutWriting() throws Exception {
    Session teacher = register("TEACHING"), student = register("LEARNING");
    JsonNode classroom = classroom(teacher), enrollment = join(student, classroom);
    String uncovered = concept(teacher, "Phương trình");
    String path = readyAssessment(teacher);
    String publication = publish(teacher, path);
    UUID assignmentId = UUID.randomUUID();
    String url = path + "/assignments/" + assignmentId;
    assertProblem(
        request(
            "PUT",
            url,
            supplementaryBody(publication, classroom, enrollment, List.of(), true),
            teacher),
        422,
        "ASSIGNMENT_CONCEPTS_REQUIRED",
        "/conceptIds");
    assertProblem(
        request(
            "PUT",
            url,
            supplementaryBody(publication, classroom, enrollment, List.of(uncovered), false),
            teacher),
        422,
        "ASSIGNMENT_CONCEPTS_REQUIRED",
        "/conceptIds");
    HttpResponse<String> response =
        request(
            "PUT",
            url,
            supplementaryBody(publication, classroom, enrollment, List.of(uncovered), true),
            teacher);
    assertProblem(response, 422, "ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED", "/conceptIds");
    assertThat(response.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/problem+json");
    JsonNode violations = json.readTree(response.body()).path("errors");
    assertThat(violations.size()).isEqualTo(1);
    JsonNode violation = violations.get(0);
    assertThat(violation.path("field").asString()).isEqualTo("/conceptIds");
    assertThat(violation.path("code").asString())
        .isEqualTo("ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED");
    assertThat(violation.path("message").asString())
        .isEqualTo(
            "Đề đã chọn không có câu hỏi nào thuộc các concept đã xác nhận. Hãy chọn đề khác hoặc điều chỉnh phạm vi.");
    for (String table :
        List.of(
            "assessment_assignments",
            "assessment_assignment_recipients",
            "assessment_assignment_concepts"))
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from assessment." + table + " where workspace_id=?::uuid",
                  Integer.class,
                  teacher.tenant()))
          .as(table)
          .isZero();
    assertThat(assignmentEventCount(teacher)).isZero();
    assertThat(
            request(
                    "PUT",
                    url,
                    assignedBody(
                        publication,
                        classroom,
                        "STUDENTS",
                        List.of(enrollment.path("id").asString())),
                    teacher)
                .statusCode())
        .isEqualTo(201);
  }

  @Test
  void diagnosticScopeHidesStandardAssignmentsEvenIfAssessmentTypeIsDiagnostic() throws Exception {
    Session teacher = register("TEACHING"), student = register("LEARNING");
    JsonNode classroom = classroom(teacher);
    join(student, classroom);
    String path =
        readyAssessment(
            teacher, "DIAGNOSTIC", readyQuestion(teacher, concept(teacher, "Phép cộng")));
    String publication = publish(teacher, path);
    String url = path + "/assignments/" + UUID.randomUUID();
    assertThat(
            request(
                    "PUT",
                    url,
                    assignedBody(publication, classroom, "CLASSROOM", List.of()),
                    teacher)
                .statusCode())
        .isEqualTo(201);
    HttpResponse<String> response = request("GET", url + "/diagnostic-scope", null, teacher);
    assertProblem(response, 404, "ASSIGNMENT_NOT_FOUND", null);
    assertThat(response.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/problem+json");
    assertThat(json.readTree(response.body()).path("detail").asString())
        .isEqualTo("Không tìm thấy lần giao bài.");
  }

  @Test
  void diagnosticScopeRequiresCurrentAssessmentAndClassroomAccess() throws Exception {
    Session teacher = register("TEACHING"), student = register("LEARNING");
    Session otherTeacher = register("TEACHING"), parent = register("PARENTING");
    JsonNode classroom = classroom(teacher), enrollment = join(student, classroom);
    String taught = concept(teacher, "Phép cộng");
    String path = readyAssessment(teacher, "QUIZ", readyQuestion(teacher, taught));
    String publication = publish(teacher, path);
    UUID assignmentId = UUID.randomUUID();
    String url = path + "/assignments/" + assignmentId;
    String body = supplementaryBody(publication, classroom, enrollment, List.of(taught), true);
    assertThat(request("PUT", url, body, teacher).statusCode()).isEqualTo(201);
    String scope = url + "/diagnostic-scope";

    assertProblem(request("GET", scope, null, otherTeacher), 404, "ASSIGNMENT_NOT_FOUND", null);
    assertProblem(
        request(
            "GET", scope.replace(path, "/api/v1/assessments/" + UUID.randomUUID()), null, teacher),
        404,
        "ASSIGNMENT_NOT_FOUND",
        null);
    assertProblem(
        request("GET", scope, null, new Session(teacher.token(), otherTeacher.tenant())),
        403,
        "CROSS_TENANT_ACCESS_DENIED",
        null);
    assertProblem(
        request("GET", scope, null, new Session(teacher.token(), null)),
        400,
        "TENANT_CONTEXT_REQUIRED",
        null);
    assertProblem(request("GET", scope, null, null), 401, "UNAUTHENTICATED", null);
    for (Session caller : List.of(student, parent))
      assertProblem(request("GET", scope, null, caller), 403, "ACCESS_DENIED", null);

    deny(teacher, "CLASSROOM_READ");
    assertThat(request("GET", scope, null, teacher).statusCode()).isEqualTo(403);
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE workspace_id=?::uuid",
        teacher.tenant());
    deny(teacher, "ASSESSMENT_MANAGE");
    assertProblem(request("GET", scope, null, teacher), 403, "ACCESS_DENIED", null);

    jdbc.update(
        "UPDATE identity.memberships SET role='REVIEWER' WHERE workspace_id=?::uuid",
        teacher.tenant());
    HttpResponse<String> permitted = request("GET", scope, null, teacher);
    assertThat(permitted.statusCode()).as(permitted.body()).isEqualTo(200);
    assertThat(data(permitted).path("assignmentId").asString()).isEqualTo(assignmentId.toString());
    assertThat(data(permitted).path("concepts").get(0).path("questionCount").asInt()).isEqualTo(1);
    assertThat(request("PUT", url, body, teacher).statusCode()).isEqualTo(403);

    deny(teacher, "CLASSROOM_READ");
    HttpResponse<String> forbidden = request("GET", scope, null, teacher);
    assertProblem(forbidden, 403, "ASSESSMENT_ACCESS_DENIED", null);
    assertThat(forbidden.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("application/problem+json");
    assertThat(json.readTree(forbidden.body()).has("data")).isFalse();
    assertThat(assignmentEventCount(teacher)).isEqualTo(1);
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE workspace_id=?::uuid AND permission_code='CLASSROOM_READ'",
        teacher.tenant());

    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE workspace_id=?::uuid",
        teacher.tenant());
    assertThat(request("GET", scope, null, teacher).statusCode()).isEqualTo(403);
  }

  private String publish(Session teacher, String path) throws Exception {
    String publication = UUID.randomUUID().toString();
    HttpResponse<String> response =
        request("PUT", path + "/publications/" + publication, publishBody(1, 1), teacher);
    assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    return publication;
  }

  private String supplementaryBody(
      String publication,
      JsonNode classroom,
      JsonNode enrollment,
      List<String> ids,
      boolean confirmed) {
    Map<String, Object> body =
        json.readValue(
            assignedBody(
                publication, classroom, "STUDENTS", List.of(enrollment.path("id").asString())),
            new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
    body.put("kind", "SUPPLEMENTARY");
    body.put("conceptIds", ids);
    body.put("conceptsConfirmed", confirmed);
    return json.writeValueAsString(body);
  }

  private int assignmentEventCount(Session teacher) {
    return jdbc.queryForObject(
        "select count(*) from platform.domain_event_outbox where event_type='assessment.assigned' and tenant_id=?::uuid",
        Integer.class,
        teacher.tenant());
  }

  private void deny(Session teacher, String permission) {
    jdbc.update(
        "INSERT INTO identity.account_permission_overrides(account_id,workspace_id,permission_code,effect) SELECT account_id,workspace_id,?,'DENY' FROM identity.memberships WHERE workspace_id=?::uuid",
        permission,
        teacher.tenant());
  }

  private void assertUniqueConstraintFallback(Session teacher, UUID existingId) {
    com.ems.teachmate.tenancy.domain.TenantContext tenant =
        new com.ems.teachmate.tenancy.domain.TenantContext(
            UUID.fromString(teacher.tenant()), UUID.randomUUID(), "assignment-unique-regression");
    com.ems.teachmate.assessment.domain.model.AssessmentAssignment original =
        assignmentStore.find(tenant, existingId).orElseThrow();
    com.ems.teachmate.assessment.domain.model.AssessmentAssignment candidate =
        new com.ems.teachmate.assessment.domain.model.AssessmentAssignment(
            UUID.randomUUID(),
            original.workspaceId(),
            original.assessmentId(),
            original.publicationId(),
            original.classroomId(),
            original.kind(),
            original.targetType(),
            original.groupLabel(),
            original.opensAt(),
            original.closesAt(),
            original.recipients(),
            original.conceptIds(),
            original.conceptsConfirmedBy(),
            original.conceptsConfirmedAt(),
            original.assignedBy(),
            original.assignedAt());
    assertThatThrownBy(
            () ->
                new org.springframework.transaction.support.TransactionTemplate(transactions)
                    .executeWithoutResult(status -> assignmentStore.save(tenant, candidate)))
        .isInstanceOfSatisfying(
            com.ems.teachmate.assessment.domain.exception.AssignmentRecipientsException.class,
            error -> {
              assertThat(error.code()).isEqualTo("ASSIGNMENT_DUPLICATE_RECIPIENT");
              assertThat(error.duplicateEnrollmentIds())
                  .containsExactlyElementsOf(
                      original.recipients().stream().map(r -> r.enrollmentId()).toList());
            });
    assertThat(
            jdbc.queryForObject(
                "select count(*) from assessment.assessment_assignments where workspace_id=?::uuid and id=?",
                Integer.class,
                teacher.tenant(),
                candidate.id()))
        .isZero();
  }
}
