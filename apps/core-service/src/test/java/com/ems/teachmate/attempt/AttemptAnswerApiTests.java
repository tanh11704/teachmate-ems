package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

class AttemptAnswerApiTests extends AttemptApiFixture {
  @Test
  void savesEditsClearsAndResumesWithSnapshotOrder() throws Exception {
    Scenario s = mixedQuestionScenario();
    JsonNode started = startAttempt(s);
    String attempt = attemptPath(started);
    String question = s.question();
    String endpoint = attempt + "/answers/" + question;
    JsonNode first =
        data(
            call(s.student(), put(endpoint), Map.of("selectedKey", "B", "expectedVersion", 0)),
            200);
    assertThat(first.path("questionId").asString()).isEqualTo(question);
    assertThat(first.path("selectedKey").asString()).isEqualTo("B");
    assertThat(first.path("version").asInt()).isEqualTo(1);
    assertThat(first.path("updatedAt").asString()).isEqualTo(NOW.toString());
    assertPrivate(first);

    at(NOW.plusSeconds(5));
    JsonNode changed =
        data(
            call(s.student(), put(endpoint), Map.of("selectedKey", "C", "expectedVersion", 1)),
            200);
    assertThat(changed.path("selectedKey").asString()).isEqualTo("C");
    assertThat(changed.path("version").asInt()).isEqualTo(2);
    assertThat(changed.path("updatedAt").asString()).isEqualTo(NOW.plusSeconds(5).toString());
    assertPrivate(changed);

    JsonNode readBack = data(read(s.student(), attempt), 200);
    assertPrivate(readBack);
    assertThat(item(readBack, question).path("answer")).isEqualTo(changed);
    assertThat(readBack.path("items").valueStream().map(node -> node.path("questionId")).toList())
        .containsExactlyElementsOf(
            started.path("items").valueStream().map(node -> node.path("questionId")).toList());
    assertThat(data(start(s.student(), s.assignmentId()), 200)).isEqualTo(readBack);

    JsonNode cleared = data(clear(s.student(), endpoint, 2), 200);
    assertThat(cleared.path("version").asInt()).isEqualTo(3);
    assertThat(cleared.path("questionId").asString()).isEqualTo(question);
    assertThat(cleared.propertyNames())
        .containsExactlyInAnyOrder("questionId", "version", "updatedAt");
    assertPrivate(cleared);
    JsonNode clearedItem = item(data(read(s.student(), attempt), 200), question);
    assertThat(clearedItem.path("answer").isNull()).isTrue();
    assertThat(clearedItem.path("answerVersion").asInt()).isEqualTo(3);
    problem(clear(s.student(), endpoint, 2), 409, "ANSWER_VERSION_CONFLICT")
        .andExpect(jsonPath("$.currentAnswer.version").value(3))
        .andExpect(jsonPath("$.currentAnswer.answer").value(nullValue()));
    assertThat(
            jdbc.queryForObject(
                "SELECT answer IS NULL FROM attempt.attempt_answers WHERE attempt_id=? AND question_id=?",
                Boolean.class,
                attemptId(started),
                UUID.fromString(question)))
        .isTrue();
    assertThat(
            data(
                    call(
                        s.student(),
                        put(endpoint),
                        Map.of("selectedKey", "B", "expectedVersion", 3)),
                    200)
                .path("version")
                .asInt())
        .isEqualTo(4);
    assertThat(answerCount(started)).isEqualTo(1);
  }

  @Test
  void concurrentWritesWithTheSameVersionHaveExactlyOneWinner() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    JsonNode started = startAttempt(s);
    String endpoint = attemptPath(started) + "/answers/" + s.question();
    CountDownLatch go = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<MockHttpServletResponse> first =
          pool.submit(() -> saveAfterSignal(go, s.student(), endpoint, "B"));
      Future<MockHttpServletResponse> second =
          pool.submit(() -> saveAfterSignal(go, s.student(), endpoint, "C"));
      go.countDown();
      MockHttpServletResponse a = first.get(20, TimeUnit.SECONDS);
      MockHttpServletResponse b = second.get(20, TimeUnit.SECONDS);
      assertThat(List.of(a.getStatus(), b.getStatus())).containsExactlyInAnyOrder(200, 409);
      JsonNode winner =
          json.readTree((a.getStatus() == 200 ? a : b).getContentAsString()).path("data");
      JsonNode loser = json.readTree((a.getStatus() == 409 ? a : b).getContentAsString());
      assertThat(loser.path("code").asString()).isEqualTo("ANSWER_VERSION_CONFLICT");
      assertThat(loser.path("currentAnswer").path("version").asInt()).isEqualTo(1);
      assertThat(loser.path("currentAnswer").path("answer").path("selectedKey"))
          .isEqualTo(winner.path("selectedKey"));
      JsonNode persisted = data(read(s.student(), attemptPath(started)), 200);
      assertThat(item(persisted, s.question()).path("answer")).isEqualTo(winner);
      assertThat(answerCount(started)).isEqualTo(1);
    }
  }

  @Test
  void staleSaveAndClearCannotOverwriteTheLatestAnswerAfterReconnect() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    JsonNode started = startAttempt(s);
    String attempt = attemptPath(started);
    String endpoint = attempt + "/answers/" + s.question();
    assertThat(item(started, s.question()).path("answerVersion").asInt(-1)).isZero();
    JsonNode first =
        data(
            call(s.student(), put(endpoint), Map.of("selectedKey", "A", "expectedVersion", 0)),
            200);
    assertThat(first.path("version").asInt()).isEqualTo(1);
    data(call(s.student(), put(endpoint), Map.of("selectedKey", "B", "expectedVersion", 1)), 200);
    at(NOW.plusSeconds(5));
    JsonNode winner =
        data(
            call(s.student(), put(endpoint), Map.of("selectedKey", "C", "expectedVersion", 2)),
            200);
    at(NOW.plusSeconds(10));
    problem(
            call(s.student(), put(endpoint), Map.of("selectedKey", "B", "expectedVersion", 1)),
            409,
            "ANSWER_VERSION_CONFLICT")
        .andExpect(jsonPath("$.currentAnswer.version").value(3))
        .andExpect(jsonPath("$.currentAnswer.answer.selectedKey").value("C"))
        .andExpect(jsonPath("$.currentAnswer.savedAt").value(NOW.plusSeconds(5).toString()));
    problem(clear(s.student(), endpoint, 1), 409, "ANSWER_VERSION_CONFLICT");
    JsonNode resumed = item(data(read(s.student(), attempt), 200), s.question());
    assertThat(resumed.path("answerVersion").asInt()).isEqualTo(3);
    assertThat(resumed.path("answer")).isEqualTo(winner);
  }

  @Test
  void savesPartialTrueFalseAndReplacesTheWholeMap() throws Exception {
    Scenario s = mixedQuestionScenario();
    JsonNode started = startAttempt(s);
    JsonNode question = questionOfType(started, "TRUE_FALSE");
    String id = question.path("questionId").asString();
    String endpoint = answerPath(started, question);
    Map<String, Boolean> partial = Map.of("A", true, "C", false);
    JsonNode saved =
        data(
            call(s.student(), put(endpoint), Map.of("statements", partial, "expectedVersion", 0)),
            200);
    assertThat(saved.path("statements")).isEqualTo(json.valueToTree(partial));
    JsonNode persisted = data(read(s.student(), attemptPath(started)), 200);
    assertThat(item(persisted, id).path("answer")).isEqualTo(saved);
    Map<String, Boolean> full = Map.of("A", true, "B", true, "C", false, "D", false);
    assertThat(
            data(
                    call(
                        s.student(),
                        put(endpoint),
                        Map.of("statements", full, "expectedVersion", 1)),
                    200)
                .path("statements"))
        .isEqualTo(json.valueToTree(full));
    Map<String, Boolean> replacement = Map.of("D", true);
    JsonNode replaced =
        data(
            call(
                s.student(),
                put(endpoint),
                Map.of("statements", replacement, "expectedVersion", 2)),
            200);
    assertThat(replaced.path("statements")).isEqualTo(json.valueToTree(replacement));
    assertThat(replaced.path("version").asInt()).isEqualTo(3);
    invalid(
        call(
            s.student(),
            put(endpoint),
            Map.of("statements", Map.of("E", true), "expectedVersion", 3)),
        "/statements");
    invalid(
        call(s.student(), put(endpoint), Map.of("statements", Map.of(), "expectedVersion", 3)),
        "/statements");
    invalid(
        raw(s.student(), endpoint, "{\"expectedVersion\":3,\"statements\":{\"A\":null}}"),
        "/statements");
    invalid(
        raw(s.student(), endpoint, "{\"expectedVersion\":3,\"statements\":{\"A\":\"true\"}}"),
        "/statements");
    assertThat(item(data(read(s.student(), attemptPath(started)), 200), id).path("answer"))
        .isEqualTo(replaced);
  }

  @Test
  void acceptsShortDraftsAndRejectsInvalidTextAndEssayRequests() throws Exception {
    Scenario s = mixedQuestionScenario();
    JsonNode started = startAttempt(s);
    JsonNode question = questionOfType(started, "SHORT_ANSWER");
    String endpoint = answerPath(started, question);
    assertThat(
            data(call(s.student(), put(endpoint), Map.of("text", " - ", "expectedVersion", 0)), 200)
                .path("text")
                .asString())
        .isEqualTo("-");
    JsonNode saved =
        data(call(s.student(), put(endpoint), Map.of("text", "1,", "expectedVersion", 1)), 200);
    assertThat(saved.path("text").asString()).isEqualTo("1,");
    for (String text : List.of("1-2", "1,,2", "--1", "abc", "12345", "", "  ")) {
      invalid(
          call(s.student(), put(endpoint), Map.of("text", text, "expectedVersion", 2)), "/text");
    }
    invalid(raw(s.student(), endpoint, "{\"expectedVersion\":2,\"text\":12}"), "/text");
    String essay = answerPath(started, questionOfType(started, "ESSAY"));
    problem(
            call(s.student(), put(essay), Map.of("text", "12", "expectedVersion", 0)),
            422,
            "ANSWER_TYPE_UNSUPPORTED")
        .andExpect(jsonPath("$.detail").value("Loại câu hỏi này chưa hỗ trợ trả lời trực tuyến."));
    problem(clear(s.student(), essay, 0), 422, "ANSWER_TYPE_UNSUPPORTED");
    JsonNode readBack = data(read(s.student(), attemptPath(started)), 200);
    assertThat(item(readBack, question.path("questionId").asString()).path("answer"))
        .isEqualTo(saved);
    assertPrivate(readBack);
    assertThat(answerCount(started)).isEqualTo(1);
  }

  @Test
  void rejectsNonSnapshotQuestionsAndMalformedOrWrongTypeRequests() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    Scenario other = scenario(1, 0, -10, 600);
    startAttempt(other);
    JsonNode started = startAttempt(s);
    String prefix = attemptPath(started) + "/answers/";
    for (String id : List.of(other.question(), UUID.randomUUID().toString())) {
      problem(
          call(s.student(), put(prefix + id), Map.of("selectedKey", "B", "expectedVersion", 0)),
          404,
          "ATTEMPT_ITEM_NOT_FOUND");
      problem(clear(s.student(), prefix + id, 0), 404, "ATTEMPT_ITEM_NOT_FOUND");
    }
    invalid(
        call(s.student(), put(prefix + s.question()), Map.of("text", "2", "expectedVersion", 0)),
        "/text");
    problem(raw(s.student(), prefix + s.question(), "{"), 400, "INVALID_REQUEST");
    problem(
        raw(s.student(), prefix + s.question(), "{\"selectedKey\":\"B\",\"unknown\":1}"),
        400,
        "INVALID_REQUEST");
    assertThat(answerCount(started)).isZero();
  }

  @Test
  void validatesRequiredVersionsAndReportsAnUntouchedAnswerAtVersionZero() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    JsonNode started = startAttempt(s);
    String endpoint = attemptPath(started) + "/answers/" + s.question();
    invalid(raw(s.student(), endpoint, "{\"selectedKey\":\"B\"}"), "/expectedVersion");
    for (String value : List.of("null", "-1", "1.1", "\"0\"", "2147483648")) {
      invalid(
          raw(s.student(), endpoint, "{\"selectedKey\":\"B\",\"expectedVersion\":" + value + "}"),
          "/expectedVersion");
    }
    invalid(clear(s.student(), endpoint, null), "/expectedVersion");
    invalid(clear(s.student(), endpoint, -1), "/expectedVersion");
    problem(clear(s.student(), endpoint, 1), 409, "ANSWER_VERSION_CONFLICT")
        .andExpect(jsonPath("$.currentAnswer.version").value(0))
        .andExpect(jsonPath("$.currentAnswer.answer").value(nullValue()))
        .andExpect(jsonPath("$.currentAnswer.savedAt").value(nullValue()));
    assertThat(answerCount(started)).isZero();
  }

  @Test
  void matchesGetAuthorizationAndCurrentEligibility() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    Actor classmate = member("STUDENT");
    Actor unrelated = member("STUDENT");
    String code =
        jdbc.queryForObject(
            "SELECT join_code FROM classroom.classrooms WHERE id=?",
            String.class,
            UUID.fromString(s.classroomId()));
    data(
        call(
            classmate,
            post("/api/v1/classrooms/join"),
            Map.of("classroomId", s.classroomId(), "code", code)),
        200);
    JsonNode started = startAttempt(s);
    String endpoint = attemptPath(started) + "/answers/" + s.question();
    JsonNode saved =
        data(
            call(s.student(), put(endpoint), Map.of("selectedKey", "B", "expectedVersion", 0)),
            200);
    problem(
        mvc.perform(
            delete(endpoint)
                .with(jwtFor(s.student()))
                .header("X-Tenant-Id", unrelated.workspaceId())
                .param("expectedVersion", "0")),
        403,
        "ASSESSMENT_ACCESS_DENIED");
    assertDenied(classmate, s, started, 404, "ATTEMPT_NOT_FOUND");
    assertDenied(unrelated, s, started, 404, "ATTEMPT_NOT_FOUND");
    assertDenied(s.teacher(), s, started, 403, "ASSESSMENT_ACCESS_DENIED");

    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=?", s.student().id());
    assertDenied(s.student(), s, started, 403, "ASSESSMENT_ACCESS_DENIED");
    jdbc.update(
        "UPDATE identity.memberships SET status='ACTIVE' WHERE account_id=?", s.student().id());
    data(
        call(
            s.student(),
            post("/api/v1/classrooms/my-enrollments/" + s.enrollment() + "/withdraw"),
            Map.of()),
        200);
    assertDenied(s.student(), s, started, 404, "ATTEMPT_NOT_FOUND");
    assertThat(answerCount(started)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM attempt.attempt_answers WHERE attempt_id=?",
                Integer.class,
                attemptId(started)))
        .isEqualTo(saved.path("version").asInt());
  }

  @Test
  void rejectsSaveAndClearAtDeadlineWithoutChangingRows() throws Exception {
    Scenario s = mixedQuestionScenario();
    JsonNode started = startAttempt(s);
    String endpoint = attemptPath(started) + "/answers/" + s.question();
    JsonNode saved =
        data(
            call(s.student(), put(endpoint), Map.of("selectedKey", "B", "expectedVersion", 0)),
            200);
    at(Instant.parse(started.path("deadline").asString()));
    problem(
        call(s.student(), put(endpoint), Map.of("selectedKey", "C", "expectedVersion", 0)),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
    problem(clear(s.student(), endpoint, 1), 409, "ATTEMPT_NOT_IN_PROGRESS");
    problem(
        call(
            s.student(),
            put(answerPath(started, questionOfType(started, "SHORT_ANSWER"))),
            Map.of("text", "1,", "expectedVersion", 0)),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
    JsonNode expired = data(read(s.student(), attemptPath(started)), 200);
    assertThat(expired.path("status").asString()).isEqualTo("EXPIRED");
    assertThat(item(expired, s.question()).path("answer")).isEqualTo(saved);
    assertThat(answerCount(started)).isEqualTo(1);
  }

  @Test
  void rejectsBothWritesWhenAttemptHasAlreadyLeftInProgress() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    JsonNode started = startAttempt(s);
    String attempt = attemptPath(started);
    String endpoint = attempt + "/answers/" + s.question();
    JsonNode saved =
        data(
            call(s.student(), put(endpoint), Map.of("selectedKey", "B", "expectedVersion", 0)),
            200);
    jdbc.update("UPDATE attempt.attempts SET status='EXPIRED' WHERE id=?", attemptId(started));
    for (int version : List.of(0, 1)) {
      problem(
          call(s.student(), put(endpoint), Map.of("selectedKey", "C", "expectedVersion", version)),
          409,
          "ATTEMPT_NOT_IN_PROGRESS");
      problem(clear(s.student(), endpoint, version), 409, "ATTEMPT_NOT_IN_PROGRESS");
    }
    assertThat(item(data(read(s.student(), attempt), 200), s.question()).path("answer"))
        .isEqualTo(saved);
  }

  private void assertDenied(Actor actor, Scenario s, JsonNode started, int status, String code)
      throws Exception {
    String path = attemptPath(started);
    String endpoint = path + "/answers/" + s.question();
    problem(read(actor, path), status, code);
    problem(
        call(actor, put(endpoint), Map.of("selectedKey", "B", "expectedVersion", 0)), status, code);
    problem(clear(actor, endpoint, 0), status, code);
  }

  private void invalid(ResultActions result, String field) throws Exception {
    problem(result, 422, "ANSWER_INVALID")
        .andExpect(jsonPath("$.errors[0].field").value(field))
        .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
  }

  private MockHttpServletResponse saveAfterSignal(
      CountDownLatch go, Actor actor, String endpoint, String key) throws Exception {
    assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
    return call(actor, put(endpoint), Map.of("selectedKey", key, "expectedVersion", 0))
        .andReturn()
        .getResponse();
  }

  private ResultActions raw(Actor actor, String path, String body) throws Exception {
    return mvc.perform(
        put(path)
            .with(jwtFor(actor))
            .header("X-Tenant-Id", actor.workspaceId())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions clear(Actor actor, String path, Integer version) throws Exception {
    MockHttpServletRequestBuilder request =
        delete(path).with(jwtFor(actor)).header("X-Tenant-Id", actor.workspaceId());
    if (version != null) request.param("expectedVersion", version.toString());
    return mvc.perform(request);
  }

  private JsonNode startAttempt(Scenario s) throws Exception {
    at(NOW);
    return data(start(s.student(), s.assignmentId()), 201);
  }

  private static String answerPath(JsonNode attempt, JsonNode question) {
    return attemptPath(attempt) + "/answers/" + question.path("questionId").asString();
  }

  private static String attemptPath(JsonNode attempt) {
    return PATH + "/" + attempt.path("attemptId").asString();
  }

  private static UUID attemptId(JsonNode attempt) {
    return UUID.fromString(attempt.path("attemptId").asString());
  }

  private static JsonNode item(JsonNode attempt, String questionId) {
    return attempt
        .path("items")
        .valueStream()
        .filter(node -> node.path("questionId").asString().equals(questionId))
        .findFirst()
        .orElseThrow();
  }

  private static JsonNode questionOfType(JsonNode attempt, String type) {
    return attempt
        .path("items")
        .valueStream()
        .filter(node -> node.path("type").asString().equals(type))
        .findFirst()
        .orElseThrow();
  }

  private int answerCount(JsonNode attempt) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM attempt.attempt_answers WHERE attempt_id=?",
        Integer.class,
        attemptId(attempt));
  }
}
