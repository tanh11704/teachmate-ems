package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.support.TestConcepts;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(properties = "teachmate.notification.mail.enabled=false")
class StudentAssignmentApiTests {
  private static final String LIST = "/api/v1/student-assignments";
  private static final Instant NOW = Instant.parse("2026-12-04T08:00:00Z");

  @Autowired WebApplicationContext context;
  @Autowired FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter;
  @Autowired JdbcTemplate jdbc;
  @Autowired ObjectMapper json;
  @MockitoBean Clock clock;
  private MockMvc mvc;

  @BeforeEach
  void setup() {
    mvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(correlationIdFilter.getFilter())
            .apply(springSecurity())
            .build();
    when(clock.instant()).thenReturn(NOW.minusSeconds(3600));
  }

  @Test
  void requiresAuthenticationAndCurrentStudentPermissionForBothOperations() throws Exception {
    Actor student = member("STUDENT");
    Actor teacher = member("TEACHER");
    Actor reviewer = member("REVIEWER");
    String detail = LIST + "/" + UUID.randomUUID();
    for (String path : List.of(LIST, detail)) {
      problem(mvc.perform(get(path)), 401, "UNAUTHENTICATED");
      problem(mvc.perform(get(path).with(jwtFor(student))), 400, "TENANT_CONTEXT_REQUIRED");
      problem(
          mvc.perform(get(path).with(jwtFor(student)).header("X-Tenant-Id", teacher.workspaceId())),
          403,
          "ASSESSMENT_ACCESS_DENIED");
      problem(read(teacher, path), 403, "ASSESSMENT_ACCESS_DENIED");
      problem(read(reviewer, path), 403, "ASSESSMENT_ACCESS_DENIED");
    }

    jdbc.update(
        """
INSERT INTO identity.account_permission_overrides(account_id, workspace_id, permission_code, effect)
VALUES (?, ?, 'ASSESSMENT_READ', 'DENY')
""",
        student.id(),
        student.workspaceId());
    problem(read(student, LIST), 403, "ASSESSMENT_ACCESS_DENIED");
    problem(read(student, detail), 403, "ASSESSMENT_ACCESS_DENIED");

    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id = ?", student.id());
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ?", student.id());
    problem(read(student, LIST), 403, "ASSESSMENT_ACCESS_DENIED");
    jdbc.update(
        "UPDATE identity.memberships SET status = 'ACTIVE' WHERE account_id = ?", student.id());
    jdbc.update("UPDATE identity.accounts SET status = 'DISABLED' WHERE id = ?", student.id());
    problem(read(student, detail), 403, "ASSESSMENT_ACCESS_DENIED");
  }

  @Test
  void listsCrossWorkspaceAssignmentsByWindowWithSafeMetadataAndPagination() throws Exception {
    Actor teacher = member("TEACHER");
    Actor student = member("STUDENT");
    JsonNode classroom = classroom(teacher, "Lớp Toán");
    String enrollment = join(student, classroom);
    String concept = concept(teacher);
    String question = readyQuestion(teacher, concept);
    String openLater = assign(teacher, classroom, question, concept, null, -100, 120);
    String openFirst = assign(teacher, classroom, question, concept, enrollment, 0, 60);
    String upcomingLater = assign(teacher, classroom, question, concept, null, 120, 600);
    String upcomingFirst = assign(teacher, classroom, question, concept, null, 60, 600);
    String expiredEarlier = assign(teacher, classroom, question, concept, null, -600, -300);
    String expiredNow = assign(teacher, classroom, question, concept, null, -300, 0);
    when(clock.instant()).thenReturn(NOW);

    JsonNode open = data(read(student, LIST + "?size=1"), 200);
    assertThat(open.path("totalItems").asLong()).isEqualTo(2);
    assertThat(open.path("totalPages").asInt()).isEqualTo(2);
    assertThat(open.path("hasNext").asBoolean()).isTrue();
    JsonNode item = open.path("items").get(0);
    assertThat(item.path("assignmentId").asString()).isEqualTo(openFirst);
    assertThat(item.path("classroomId").asString()).isEqualTo(classroom.path("id").asString());
    assertThat(item.path("classroomName").asString()).isEqualTo("Lớp Toán");
    assertThat(item.path("subject").asString()).isEqualTo("Toán");
    assertThat(item.path("status").asString()).isEqualTo("OPEN");
    assertThat(item.path("startable").asBoolean()).isTrue();
    assertThat(item.path("durationSeconds").asInt()).isEqualTo(0);
    assertThat(item.path("opensAt").asString()).isEqualTo(NOW.toString());
    assertThat(item.path("closesAt").asString()).isEqualTo(NOW.plusSeconds(60).toString());
    assertThat(item.path("attemptsUsed").asInt()).isZero();
    assertThat(item.path("maxAttempts").asInt()).isEqualTo(2);
    assertThat(item.path("attemptsRemaining").asInt()).isEqualTo(2);
    assertPrivate(item);
    assertPrivate(data(read(student, LIST + "/" + openFirst), 200));

    JsonNode secondPage = data(read(student, LIST + "?page=1&size=1"), 200);
    assertThat(secondPage.path("hasNext").asBoolean()).isFalse();
    assertThat(secondPage.path("items").get(0).path("assignmentId").asString())
        .isEqualTo(openLater);
    JsonNode pastEnd = data(read(student, LIST + "?page=2147483647&size=100"), 200);
    assertThat(pastEnd.path("items").size()).isZero();
    assertThat(pastEnd.path("totalItems").asInt()).isEqualTo(2);

    assertBucket(student, "UPCOMING", "UPCOMING", upcomingFirst, upcomingLater);
    assertBucket(student, "DONE", "MISSED", expiredNow, expiredEarlier);
    for (String id : List.of(upcomingFirst, expiredNow)) {
      JsonNode detail = data(read(student, LIST + "/" + id), 200);
      assertThat(detail.path("startable").asBoolean()).isFalse();
      assertPrivate(detail);
    }
  }

  @Test
  void hidesAssignmentsAfterEnrollmentEndsAndFromLateJoinersAndOtherClasses() throws Exception {
    Actor teacher = member("TEACHER");
    Actor student = member("STUDENT");
    Actor late = member("STUDENT");
    Actor other = member("STUDENT");
    JsonNode classroom = classroom(teacher, "Lớp đã giao");
    String enrollment = join(student, classroom);
    JsonNode otherClassroom = classroom(member("TEACHER"), "Lớp khác workspace");
    String otherEnrollment = join(other, otherClassroom);
    String concept = concept(teacher);
    String assignment =
        assign(teacher, classroom, readyQuestion(teacher, concept), concept, null, -60, 300);
    join(late, classroom);
    when(clock.instant()).thenReturn(NOW);
    assertThat(data(read(student, LIST), 200).path("totalItems").asInt()).isEqualTo(1);
    hidden(other, assignment);
    hidden(late, assignment);
    problem(read(student, LIST + "/" + UUID.randomUUID()), 404, "ASSIGNMENT_NOT_FOUND");

    // Model an inconsistent legacy assignment. The assessment schema has no cross-context FK.
    // The recipient is enrolled in each workspace and classroom, but never in this exact pair.
    join(other, classroom);
    UUID mismatched = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO assessment.assessment_assignments(
          id, workspace_id, assessment_id, publication_id, classroom_id, kind, target_type,
          opens_at, closes_at, recipient_count, assigned_by, assigned_at)
        SELECT ?, workspace_id, assessment_id, publication_id, ?, 'STANDARD', 'STUDENTS',
          opens_at, closes_at, 1, assigned_by, assigned_at
        FROM assessment.assessment_assignments WHERE id = ?
        """,
        mismatched,
        UUID.fromString(otherClassroom.path("id").asString()),
        UUID.fromString(assignment));
    jdbc.update(
        """
        INSERT INTO assessment.assessment_assignment_recipients(
          workspace_id, assignment_id, assessment_id, enrollment_id, student_id, position)
        SELECT workspace_id, id, assessment_id, ?, ?, 0
        FROM assessment.assessment_assignments WHERE id = ?
        """,
        UUID.fromString(otherEnrollment),
        other.id(),
        mismatched);
    hidden(other, mismatched.toString());
    problem(
        call(other, post("/api/v1/attempts"), Map.of("assignmentId", mismatched)),
        404,
        "ASSIGNMENT_NOT_FOUND");

    String enrollmentPath =
        "/api/v1/classrooms/" + classroom.path("id").asString() + "/enrollments/" + enrollment;
    data(call(teacher, post(enrollmentPath + "/remove")), 200);
    hidden(student, assignment);
    data(call(teacher, post(enrollmentPath + "/restore")), 200);
    data(read(student, LIST + "/" + assignment), 200);
    data(call(student, post("/api/v1/classrooms/my-enrollments/" + enrollment + "/withdraw")), 200);
    hidden(student, assignment);
  }

  @Test
  void joiningAndSkippingSupplementaryStillAllowsClassAndIndividualStandardAttempts()
      throws Exception {
    Actor teacher = member("TEACHER");
    Actor first = member("STUDENT");
    Actor late = member("STUDENT");
    JsonNode classroom = classroom(teacher, "Lớp mới");

    join(first, classroom);
    assertThat(assignmentCount(teacher, "STANDARD")).isZero();
    assertThat(assignmentCount(teacher, "SUPPLEMENTARY")).isZero();
    assertThat(assignmentEventCount(teacher)).isZero();

    String question = readyQuestion(teacher, concept(teacher));
    PublishedAssessment exam = publish(teacher, question);
    String common = standardAssignment(teacher, classroom, exam, null);
    String commonPath = exam.path() + "/assignments/" + common;
    int assignmentsBeforeLateJoin = assignmentCount(teacher, "STANDARD");
    int eventsBeforeLateJoin = assignmentEventCount(teacher);
    String lateEnrollment = join(late, classroom);
    assertThat(assignmentCount(teacher, "STANDARD")).isEqualTo(assignmentsBeforeLateJoin);
    assertThat(assignmentCount(teacher, "SUPPLEMENTARY")).isZero();
    assertThat(assignmentEventCount(teacher)).isEqualTo(eventsBeforeLateJoin);
    String state =
        jdbc.queryForObject(
            "SELECT status FROM classroom.enrollments WHERE id=?::uuid AND workspace_id=?",
            String.class,
            lateEnrollment,
            teacher.workspaceId());
    assertThat(state).isEqualTo("ACTIVE");
    read(teacher, commonPath)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.lateJoinerEnrollmentIds[0]").value(lateEnrollment));

    String individual = standardAssignment(teacher, classroom, exam, lateEnrollment);
    read(teacher, commonPath)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.lateJoinerEnrollmentIds").isEmpty());

    when(clock.instant()).thenReturn(NOW);
    assertCanStartStandard(first, common);
    assertCanStartStandard(late, individual);
    assertThat(assignmentCount(teacher, "SUPPLEMENTARY")).isZero();
    for (String id : List.of(common, individual))
      problem(
          read(teacher, exam.path() + "/assignments/" + id + "/diagnostic-scope"),
          404,
          "ASSIGNMENT_NOT_FOUND");
  }

  private int assignmentCount(Actor teacher, String kind) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM assessment.assessment_assignments WHERE workspace_id=? AND kind=?",
        Integer.class,
        teacher.workspaceId(),
        kind);
  }

  private int assignmentEventCount(Actor teacher) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM platform.domain_event_outbox WHERE tenant_id=? AND event_type='assessment.assigned'",
        Integer.class,
        teacher.workspaceId());
  }

  private String standardAssignment(
      Actor teacher, JsonNode classroom, PublishedAssessment exam, String enrollment)
      throws Exception {
    String id = UUID.randomUUID().toString();
    Map<String, Object> body =
        new java.util.LinkedHashMap<>(
            Map.of(
                "publicationId", exam.publication(),
                "classroomId", classroom.path("id").asString(),
                "kind", "STANDARD",
                "targetType", enrollment == null ? "CLASSROOM" : "STUDENTS",
                "opensAt", NOW.minusSeconds(60),
                "closesAt", NOW.plusSeconds(300)));
    if (enrollment != null) body.put("enrollmentIds", List.of(enrollment));
    data(call(teacher, put(exam.path() + "/assignments/" + id), body), 201);
    return id;
  }

  private void assertCanStartStandard(Actor student, String id) throws Exception {
    read(student, LIST + "?status=OPEN")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].assignmentId").value(id));
    read(student, LIST + "/" + id)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.startable").value(true));
    call(student, post("/api/v1/attempts"), Map.of("assignmentId", id))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.assignmentId").value(id))
        .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
  }

  @Test
  void anArchivedClassOrEnrollmentWithNoOpenPeriodCannotGrantAccess() throws Exception {
    Actor teacher = member("TEACHER");
    Actor student = member("STUDENT");
    JsonNode archived = classroom(teacher, "Lớp lưu trữ");
    JsonNode closedPeriod = classroom(teacher, "Lớp đã kết thúc kỳ ghi danh");
    join(student, archived);
    String enrollment = join(student, closedPeriod);
    String concept = concept(teacher);
    String question = readyQuestion(teacher, concept);
    String archivedAssignment = assign(teacher, archived, question, concept, null, -60, 300);
    String closedPeriodAssignment =
        assign(teacher, closedPeriod, question, concept, null, -60, 300);
    when(clock.instant()).thenReturn(NOW);
    assertThat(data(read(student, LIST), 200).path("totalItems").asInt()).isEqualTo(2);

    data(
        call(teacher, post("/api/v1/classrooms/" + archived.path("id").asString() + "/archive")),
        200);
    jdbc.update(
        """
        UPDATE classroom.enrollment_periods
        SET ended_at = ?, end_status = 'WITHDRAWN', ended_by = ?
        WHERE enrollment_id = ? AND ended_at IS NULL
        """,
        NOW.atOffset(ZoneOffset.UTC),
        student.id(),
        UUID.fromString(enrollment));
    hidden(student, archivedAssignment);
    hidden(student, closedPeriodAssignment);
  }

  @Test
  void validatesFiltersAndPaginationUsingCorrelatedProblems() throws Exception {
    Actor student = member("STUDENT");
    problem(read(student, LIST + "?status=MISSED"), 422, "STUDENT_ASSIGNMENT_FILTER_INVALID")
        .andExpect(jsonPath("$.errors[0].field").value("/status"));
    problem(read(student, LIST + "?page=-1"), 422, "VALIDATION_ERROR")
        .andExpect(jsonPath("$.errors[0].field").value("/page"));
    problem(read(student, LIST + "?size=101"), 422, "VALIDATION_ERROR")
        .andExpect(jsonPath("$.errors[0].field").value("/size"));
    problem(read(student, LIST + "/invalid-id"), 400, "INVALID_REQUEST");
  }

  private void hidden(Actor student, String assignment) throws Exception {
    JsonNode empty = data(read(student, LIST), 200);
    assertThat(empty.path("items").size()).isZero();
    assertThat(empty.path("totalItems").asLong()).isZero();
    assertThat(empty.path("totalPages").asInt()).isZero();
    assertThat(empty.path("hasNext").asBoolean()).isFalse();
    problem(read(student, LIST + "/" + assignment), 404, "ASSIGNMENT_NOT_FOUND");
  }

  private void assertBucket(
      Actor student, String bucket, String status, String first, String second) throws Exception {
    JsonNode items = data(read(student, LIST + "?status=" + bucket), 200).path("items");
    assertThat(items.size()).isEqualTo(2);
    assertThat(items.get(0).path("assignmentId").asString()).isEqualTo(first);
    assertThat(items.get(1).path("assignmentId").asString()).isEqualTo(second);
    for (JsonNode item : items) {
      assertThat(item.path("status").asString()).isEqualTo(status);
      assertThat(item.path("startable").asBoolean()).isFalse();
      assertThat(item.path("attemptsUsed").asInt()).isZero();
    }
  }

  private static void assertPrivate(JsonNode item) {
    assertThat(item.path("title").asString()).isEqualTo("Ôn tập phân số");
    for (String field :
        List.of(
            "groupLabel",
            "kind",
            "targetType",
            "conceptIds",
            "publicationId",
            "workspaceId",
            "items",
            "questions")) {
      assertThat(item.has(field)).as(field).isFalse();
    }
    assertThat(item.toString()).doesNotContain("Nhóm cần hỗ trợ", "bổ sung");
  }

  private Actor member(String role) {
    Actor actor = new Actor(UUID.randomUUID(), UUID.randomUUID());
    jdbc.update(
        "INSERT INTO identity.accounts(id, email) VALUES (?, ?)",
        actor.id(),
        actor.id() + "@example.test");
    jdbc.update(
        "INSERT INTO organization.workspaces(id, name, type) VALUES (?, 'TM-60', 'PERSONAL')",
        actor.workspaceId());
    jdbc.update(
        """
        INSERT INTO identity.memberships(id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, ?, 'ACTIVE')
        """,
        UUID.randomUUID(),
        actor.id(),
        actor.workspaceId(),
        role);
    return actor;
  }

  private JsonNode classroom(Actor teacher, String name) throws Exception {
    return data(
        call(teacher, post("/api/v1/classrooms"), Map.of("name", name, "subject", "Toán")), 201);
  }

  private String join(Actor student, JsonNode classroom) throws Exception {
    return data(
            call(
                student,
                post("/api/v1/classrooms/join"),
                Map.of(
                    "classroomId",
                    classroom.path("id").asString(),
                    "code",
                    classroom.path("joinCode").asString())),
            200)
        .path("id")
        .asString();
  }

  private String concept(Actor teacher) {
    return TestConcepts.concept(jdbc, teacher.workspaceId(), "fraction", "ACTIVE").toString();
  }

  private String readyQuestion(Actor teacher, String concept) throws Exception {
    String question =
        data(
                call(
                    teacher,
                    post("/api/v1/questions"),
                    Map.of(
                        "content",
                        "Tính 1+1",
                        "type",
                        "SHORT_ANSWER",
                        "answerItems",
                        List.of(),
                        "shortAnswer",
                        "2",
                        "shortAnswerMaxLength",
                        4,
                        "subject",
                        "Toán",
                        "expectedTimeSeconds",
                        60,
                        "cognitiveLevel",
                        "NHAN_BIET",
                        "visibility",
                        "PRIVATE",
                        "conceptIds",
                        List.of(concept))),
                201)
            .path("id")
            .asString();
    data(
        call(
            teacher,
            post("/api/v1/questions/" + question + "/lifecycle-transitions"),
            Map.of("targetLifecycle", "READY", "expectedVersion", 1)),
        200);
    return question;
  }

  private String assign(
      Actor teacher,
      JsonNode classroom,
      String question,
      String concept,
      String groupEnrollment,
      int opens,
      int closes)
      throws Exception {
    PublishedAssessment exam = publish(teacher, question);
    Map<String, Object> assignment =
        new java.util.LinkedHashMap<>(
            Map.of(
                "publicationId",
                exam.publication(),
                "classroomId",
                classroom.path("id").asString(),
                "targetType",
                groupEnrollment == null ? "CLASSROOM" : "GROUP",
                "opensAt",
                NOW.plusSeconds(opens),
                "closesAt",
                NOW.plusSeconds(closes)));
    if (groupEnrollment != null) {
      assignment.put("kind", "SUPPLEMENTARY");
      assignment.put("enrollmentIds", List.of(groupEnrollment));
      assignment.put("groupLabel", "Nhóm cần hỗ trợ");
      assignment.put("conceptIds", List.of(concept));
      assignment.put("conceptsConfirmed", true);
    }
    String id = UUID.randomUUID().toString();
    data(call(teacher, put(exam.path() + "/assignments/" + id), assignment), 201);
    return id;
  }

  private PublishedAssessment publish(Actor teacher, String question) throws Exception {
    String assessment = "/api/v1/assessments/" + UUID.randomUUID();
    data(
        call(
            teacher,
            put(assessment),
            Map.of(
                "title",
                "Ôn tập phân số",
                "type",
                "HOMEWORK",
                "expectedVersion",
                0,
                "policy",
                Map.of(
                    "durationSeconds",
                    0,
                    "maxAttempts",
                    2,
                    "opensAt",
                    NOW.minusSeconds(7200),
                    "closesAt",
                    NOW.plusSeconds(7200),
                    "feedbackReleaseMode",
                    "AFTER_WINDOW_CLOSE",
                    "feedbackDetailLevel",
                    "SCORE_AND_CORRECTNESS",
                    "shuffleQuestions",
                    true,
                    "shuffleAnswers",
                    false,
                    "reconnectGraceSeconds",
                    60))),
        201);
    data(
        call(
            teacher,
            put(assessment + "/items"),
            Map.of(
                "expectedItemsVersion",
                0,
                "items",
                List.of(Map.of("questionId", question, "questionVersion", 2, "points", 2)))),
        200);
    String publication = UUID.randomUUID().toString();
    data(
        call(
            teacher,
            put(assessment + "/publications/" + publication),
            Map.of("expectedPolicyVersion", 1, "expectedItemsVersion", 1)),
        201);
    return new PublishedAssessment(assessment, publication);
  }

  private record PublishedAssessment(String path, String publication) {}

  private static RequestPostProcessor jwtFor(Actor actor) {
    return jwt()
        .jwt(
            token ->
                token
                    .subject(actor.id().toString())
                    .claim("memberships", List.of(actor.workspaceId().toString())));
  }

  private ResultActions read(Actor actor, String path) throws Exception {
    return call(actor, get(path));
  }

  private ResultActions call(Actor actor, MockHttpServletRequestBuilder request, Object body)
      throws Exception {
    return call(
        actor,
        request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
  }

  private ResultActions call(Actor actor, MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(
        request
            .with(jwtFor(actor))
            .header("X-Tenant-Id", actor.workspaceId())
            .header("Idempotency-Key", UUID.randomUUID()));
  }

  private JsonNode data(ResultActions actions, int status) throws Exception {
    return json.readTree(
            actions
                .andExpect(status().is(status))
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
        .path("data");
  }

  private static ResultActions problem(ResultActions actions, int status, String code)
      throws Exception {
    return actions
        .andExpect(status().is(status))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value(code))
        .andExpect(
            result -> {
              String id = result.getResponse().getHeader(CorrelationIdFilter.HEADER);
              assertThat(id).isNotBlank();
              jsonPath("$.correlationId").value(id).match(result);
            });
  }

  private record Actor(UUID id, UUID workspaceId) {}
}
