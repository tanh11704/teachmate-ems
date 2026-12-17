package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.attempt.application.port.out.AttemptRandom;
import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.support.TestConcepts;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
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
public abstract class AttemptApiFixture {
  protected static final String PATH = "/api/v1/attempts";
  protected static final Instant NOW = Instant.parse("2026-12-04T09:30:00Z");

  @Autowired WebApplicationContext context;
  @Autowired FilterRegistrationBean<CorrelationIdFilter> correlation;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired protected ObjectMapper json;
  @MockitoBean Clock clock;
  @MockitoSpyBean AttemptRandom random;
  protected MockMvc mvc;

  @BeforeEach
  void setUpMvc() {
    mvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(correlation.getFilter())
            .apply(springSecurity())
            .build();
    at(NOW.minusSeconds(3600));
  }

  protected void at(Instant now) {
    when(clock.instant()).thenReturn(now);
  }

  protected Actor member(String role) {
    Actor actor = new Actor(UUID.randomUUID(), UUID.randomUUID());
    jdbc.update(
        "INSERT INTO identity.accounts(id, email) VALUES (?, ?)",
        actor.id(),
        actor.id() + "@example.test");
    jdbc.update(
        "INSERT INTO organization.workspaces(id, name, type) VALUES (?, 'TM-61', 'PERSONAL')",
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

  protected Scenario scenario(int maxAttempts, int duration, long opens, long closes)
      throws Exception {
    return scenario(maxAttempts, duration, opens, closes, false);
  }

  Scenario scenario(int maxAttempts, int duration, long opens, long closes, boolean supplementary)
      throws Exception {
    return scenario(
        maxAttempts, duration, opens, closes, supplementary, false, null, DEFAULT_FEEDBACK);
  }

  protected Scenario mixedQuestionScenario() throws Exception {
    return scenario(1, 0, -10, 600, false, true, null, DEFAULT_FEEDBACK);
  }

  Scenario scenarioWithPeer(Actor peer) throws Exception {
    return scenario(2, 1200, -60, 300, false, false, peer, DEFAULT_FEEDBACK);
  }

  Scenario scoringScenario(String mode, String level, boolean withEssay) throws Exception {
    return scenario(
        1, 0, -10, 600, false, true, null, new FeedbackSettings(mode, level, withEssay));
  }

  private static final FeedbackSettings DEFAULT_FEEDBACK =
      new FeedbackSettings("AFTER_WINDOW_CLOSE", "SCORE_AND_CORRECTNESS", true);

  private record FeedbackSettings(String mode, String level, boolean withEssay) {}

  private Scenario scenario(
      int maxAttempts,
      int duration,
      long opens,
      long closes,
      boolean supplementary,
      boolean mixedQuestions,
      Actor peer,
      FeedbackSettings feedback)
      throws Exception {
    Actor teacher = member("TEACHER");
    Actor student = member("STUDENT");
    JsonNode classroom =
        data(
            call(
                teacher,
                post("/api/v1/classrooms").header("Idempotency-Key", UUID.randomUUID()),
                Map.of("name", "Lớp Toán", "subject", "Toán")),
            201);
    String classroomId = classroom.path("id").asString();
    String enrollment =
        data(
                call(
                    student,
                    post("/api/v1/classrooms/join"),
                    Map.of(
                        "classroomId", classroomId, "code", classroom.path("joinCode").asString())),
                200)
            .path("id")
            .asString();
    if (peer != null) {
      data(
          call(
              peer,
              post("/api/v1/classrooms/join"),
              Map.of("classroomId", classroomId, "code", classroom.path("joinCode").asString())),
          200);
    }
    UUID assessmentId = UUID.randomUUID();
    UUID publicationId = UUID.randomUUID();
    String concept =
        TestConcepts.concept(jdbc, teacher.workspaceId(), "fraction", "ACTIVE").toString();
    String question = question(teacher, concept, "Phân số nào lớn hơn?");
    Scenario target =
        new Scenario(
            teacher,
            student,
            classroomId,
            enrollment,
            assessmentId,
            publicationId,
            null,
            concept,
            question);
    revise(
        target, 0, "Ôn tập phân số", maxAttempts, duration, feedback.level(), feedback.mode(), 201);
    if (mixedQuestions) {
      List<String> questions =
          new java.util.ArrayList<>(
              List.of(
                  question,
                  question(teacher, concept, "Mệnh đề nào đúng?", "TRUE_FALSE"),
                  question(teacher, concept, "Phân số nào nhỏ hơn?"),
                  question(teacher, concept, "Tính kết quả.", "SHORT_ANSWER")));
      if (feedback.withEssay())
        questions.add(question(teacher, concept, "Giải thích cách tính.", "ESSAY"));
      items(target, 0, questions.toArray(String[]::new));
    } else {
      items(target, 0, question);
    }
    publish(target, publicationId, 1, 1, 201);
    UUID assignmentId = assign(target, opens, closes, supplementary);
    return new Scenario(
        teacher,
        student,
        classroomId,
        enrollment,
        assessmentId,
        publicationId,
        assignmentId,
        concept,
        question);
  }

  protected UUID assign(Scenario s, long opens, long closes, boolean supplementary)
      throws Exception {
    UUID assignmentId = UUID.randomUUID();
    Map<String, Object> body =
        new java.util.HashMap<>(
            Map.of(
                "publicationId",
                s.publicationId(),
                "classroomId",
                s.classroomId(),
                "targetType",
                supplementary ? "STUDENTS" : "CLASSROOM",
                "opensAt",
                NOW.plusSeconds(opens),
                "closesAt",
                NOW.plusSeconds(closes)));
    if (supplementary) {
      body.put("kind", "SUPPLEMENTARY");
      body.put("enrollmentIds", List.of(s.enrollment()));
      body.put("conceptIds", List.of(s.concept()));
      body.put("conceptsConfirmed", true);
    }
    data(call(s.teacher(), put(s.assessmentPath() + "/assignments/" + assignmentId), body), 201);
    return assignmentId;
  }

  protected String question(Actor teacher, String concept, String content) throws Exception {
    return question(teacher, concept, content, "MULTIPLE_CHOICE");
  }

  private String question(Actor teacher, String concept, String content, String type)
      throws Exception {
    Map<String, Object> body =
        new HashMap<>(
            Map.of(
                "content",
                content,
                "type",
                type,
                "subject",
                "Toán",
                "expectedTimeSeconds",
                60,
                "cognitiveLevel",
                "NHAN_BIET",
                "visibility",
                "PRIVATE",
                "conceptIds",
                List.of(concept)));
    switch (type) {
      case "SHORT_ANSWER" -> {
        body.put("shortAnswer", "2");
        body.put("shortAnswerMaxLength", 4);
      }
      case "ESSAY" -> body.put("gradingGuide", "Chấm theo từng bước.");
      default ->
          body.put(
              "answerItems",
              List.of(
                  Map.of("itemKey", "A", "content", "1/2", "correct", true),
                  Map.of("itemKey", "B", "content", "1/3", "correct", false),
                  Map.of("itemKey", "C", "content", "1/4", "correct", false),
                  Map.of("itemKey", "D", "content", "1/5", "correct", false)));
    }
    String id =
        data(
                call(
                    teacher,
                    post("/api/v1/questions").header("Idempotency-Key", UUID.randomUUID()),
                    body),
                201)
            .path("id")
            .asString();
    data(
        call(
            teacher,
            post("/api/v1/questions/" + id + "/lifecycle-transitions"),
            Map.of("targetLifecycle", "READY", "expectedVersion", 1)),
        200);
    return id;
  }

  void revise(
      Scenario s, int version, String title, int max, int duration, String feedback, int status)
      throws Exception {
    revise(s, version, title, max, duration, feedback, "AFTER_WINDOW_CLOSE", status);
  }

  private void revise(
      Scenario s,
      int version,
      String title,
      int max,
      int duration,
      String feedback,
      String mode,
      int status)
      throws Exception {
    revise(s, version, title, max, duration, feedback, mode, status, "HOMEWORK");
  }

  protected void revise(
      Scenario s,
      int version,
      String title,
      int max,
      int duration,
      String feedback,
      String mode,
      int status,
      String type)
      throws Exception {
    data(
        call(
            s.teacher(),
            put(s.assessmentPath()),
            Map.of(
                "title",
                title,
                "type",
                type,
                "expectedVersion",
                version,
                "policy",
                Map.of(
                    "durationSeconds",
                    duration,
                    "maxAttempts",
                    max,
                    "opensAt",
                    NOW.minusSeconds(7200),
                    "closesAt",
                    NOW.plusSeconds(9000),
                    "feedbackReleaseMode",
                    mode,
                    "feedbackDetailLevel",
                    feedback,
                    "shuffleQuestions",
                    true,
                    "shuffleAnswers",
                    true,
                    "reconnectGraceSeconds",
                    60))),
        status);
  }

  protected void items(Scenario s, int version, String... questions) throws Exception {
    List<Map<String, Object>> items =
        java.util.Arrays.stream(questions)
            .map(
                question ->
                    Map.<String, Object>of(
                        "questionId", question, "questionVersion", 2, "points", 2))
            .toList();
    data(
        call(
            s.teacher(),
            put(s.assessmentPath() + "/items"),
            Map.of("expectedItemsVersion", version, "items", items)),
        200);
  }

  ResultActions publication(Scenario s, UUID publication, int policy, int items) throws Exception {
    return call(
        s.teacher(),
        put(s.assessmentPath() + "/publications/" + publication),
        Map.of("expectedPolicyVersion", policy, "expectedItemsVersion", items));
  }

  protected void publish(Scenario s, UUID publication, int policy, int items, int status)
      throws Exception {
    data(publication(s, publication, policy, items), status);
  }

  ResultActions start(Actor student, UUID assignmentId) throws Exception {
    return call(student, post(PATH), Map.of("assignmentId", assignmentId));
  }

  protected String started(Scenario scenario) throws Exception {
    at(NOW);
    return data(start(scenario.student(), scenario.assignmentId()), 201)
        .path("attemptId")
        .asString();
  }

  protected ResultActions submit(Actor student, String id, UUID key, Map<String, Integer> versions)
      throws Exception {
    return call(
        student,
        post(PATH + "/" + id + "/submit").header("Idempotency-Key", key),
        Map.of("answerVersions", versions));
  }

  JsonNode envelope(ResultActions actions, int status) throws Exception {
    MockHttpServletResponse response =
        actions.andExpect(header().exists("X-Correlation-Id")).andReturn().getResponse();
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
    return json.readTree(response.getContentAsByteArray());
  }

  int receiptCount(String id) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM attempt.submission_receipts WHERE attempt_id=?",
        Integer.class,
        UUID.fromString(id));
  }

  JsonNode outbox(String id) {
    return json.readTree(
        jdbc.queryForObject(
            """
        SELECT payload::text FROM platform.domain_event_outbox
        WHERE aggregate_id=? AND event_type='attempt.submitted'
        """,
            String.class,
            UUID.fromString(id)));
  }

  protected ResultActions read(Actor actor, String path) throws Exception {
    return mvc.perform(get(path).with(jwtFor(actor)).header("X-Tenant-Id", actor.workspaceId()));
  }

  protected ResultActions call(Actor actor, MockHttpServletRequestBuilder request, Object body)
      throws Exception {
    return mvc.perform(
        request
            .with(jwtFor(actor))
            .header("X-Tenant-Id", actor.workspaceId())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(body)));
  }

  protected RequestPostProcessor jwtFor(Actor actor) {
    return jwt()
        .jwt(
            token ->
                token
                    .subject(actor.id().toString())
                    .claim("memberships", List.of(actor.workspaceId().toString())));
  }

  protected JsonNode data(ResultActions result, int expected) throws Exception {
    MockHttpServletResponse response = result.andReturn().getResponse();
    assertThat(response.getStatus())
        .as("Response body: %s", response.getContentAsString())
        .isEqualTo(expected);
    return json.readTree(response.getContentAsByteArray()).path("data");
  }

  protected ResultActions problem(ResultActions result, int expected, String code)
      throws Exception {
    return result
        .andExpect(status().is(expected))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value(code))
        .andExpect(jsonPath("$.correlationId").isString());
  }

  int countAttempts(UUID assignment) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM attempt.attempts WHERE assignment_id=?", Integer.class, assignment);
  }

  void assertPrivate(JsonNode data) {
    for (String field :
        List.of(
            "workspaceId",
            "assessmentId",
            "publicationId",
            "policyVersion",
            "points",
            "totalPoints",
            "correct",
            "correctAnswer",
            "normalizedAnswer",
            "shortAnswer",
            "scoringRule",
            "explanation",
            "gradingGuide",
            "rubric")) {
      assertThat(data.findValues(field)).as(field).isEmpty();
    }
  }

  public record Actor(UUID id, UUID workspaceId) {}

  public record Scenario(
      Actor teacher,
      Actor student,
      String classroomId,
      String enrollment,
      UUID assessmentId,
      UUID publicationId,
      UUID assignmentId,
      String concept,
      String question) {
    public String assessmentPath() {
      return "/api/v1/assessments/" + assessmentId;
    }
  }
}
