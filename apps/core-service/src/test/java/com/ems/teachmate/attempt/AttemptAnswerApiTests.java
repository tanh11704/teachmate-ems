package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class AttemptAnswerApiTests extends AttemptApiFixture {
  @Test
  void savesEditsClearsAndResumesWithSnapshotOrder() throws Exception {
    Scenario s = mixedQuestionScenario();
    JsonNode started = startAttempt(s);
    String attempt = attemptPath(started);
    String question = s.question();
    String endpoint = attempt + "/answers/" + question;
    JsonNode first = data(call(s.student(), put(endpoint), Map.of("selectedKey", "B")), 200);
    assertThat(first.path("questionId").asString()).isEqualTo(question);
    assertThat(first.path("selectedKey").asString()).isEqualTo("B");
    assertThat(first.path("version").asInt()).isEqualTo(1);
    assertThat(first.path("updatedAt").asString()).isEqualTo(NOW.toString());
    assertPrivate(first);

    at(NOW.plusSeconds(5));
    JsonNode changed = data(call(s.student(), put(endpoint), Map.of("selectedKey", "C")), 200);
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

    JsonNode cleared = data(clear(s.student(), endpoint), 200);
    assertThat(cleared.path("version").asInt()).isEqualTo(3);
    assertThat(cleared.path("questionId").asString()).isEqualTo(question);
    assertThat(cleared.propertyNames())
        .containsExactlyInAnyOrder("questionId", "version", "updatedAt");
    assertPrivate(cleared);
    assertThat(item(data(read(s.student(), attempt), 200), question).path("answer").isNull())
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT answer IS NULL FROM attempt.attempt_answers WHERE attempt_id=? AND question_id=?",
                Boolean.class,
                attemptId(started),
                UUID.fromString(question)))
        .isTrue();
    assertThat(
            data(call(s.student(), put(endpoint), Map.of("selectedKey", "B")), 200)
                .path("version")
                .asInt())
        .isEqualTo(4);
    assertThat(answerCount(started)).isEqualTo(1);
  }

  @Test
  void concurrentWritesReceiveDistinctVersionsAndTheLastVersionWins() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    JsonNode started = startAttempt(s);
    String endpoint = attemptPath(started) + "/answers/" + s.question();
    CountDownLatch go = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<JsonNode> first = pool.submit(() -> saveAfterSignal(go, s.student(), endpoint, "B"));
      Future<JsonNode> second = pool.submit(() -> saveAfterSignal(go, s.student(), endpoint, "C"));
      go.countDown();
      JsonNode a = first.get(20, TimeUnit.SECONDS);
      JsonNode b = second.get(20, TimeUnit.SECONDS);
      assertThat(List.of(a.path("version").asInt(), b.path("version").asInt()))
          .containsExactlyInAnyOrder(1, 2);
      JsonNode persisted = data(read(s.student(), attemptPath(started)), 200);
      assertThat(item(persisted, s.question()).path("answer"))
          .isEqualTo(a.path("version").asInt() == 2 ? a : b);
      assertThat(answerCount(started)).isEqualTo(1);
    }
  }

  @Test
  void savesPartialTrueFalseAndReplacesTheWholeMap() throws Exception {
    Scenario s = mixedQuestionScenario();
    JsonNode started = startAttempt(s);
    JsonNode question = questionOfType(started, "TRUE_FALSE");
    String id = question.path("questionId").asString();
    String endpoint = answerPath(started, question);
    Map<String, Boolean> partial = Map.of("A", true, "C", false);
    JsonNode saved = data(call(s.student(), put(endpoint), Map.of("statements", partial)), 200);
    assertThat(saved.path("statements")).isEqualTo(json.valueToTree(partial));
    JsonNode persisted = data(read(s.student(), attemptPath(started)), 200);
    assertThat(item(persisted, id).path("answer")).isEqualTo(saved);
    Map<String, Boolean> full = Map.of("A", true, "B", true, "C", false, "D", false);
    assertThat(
            data(call(s.student(), put(endpoint), Map.of("statements", full)), 200)
                .path("statements"))
        .isEqualTo(json.valueToTree(full));
    Map<String, Boolean> replacement = Map.of("D", true);
    JsonNode replaced =
        data(call(s.student(), put(endpoint), Map.of("statements", replacement)), 200);
    assertThat(replaced.path("statements")).isEqualTo(json.valueToTree(replacement));
    assertThat(replaced.path("version").asInt()).isEqualTo(3);
    invalid(
        call(s.student(), put(endpoint), Map.of("statements", Map.of("E", true))), "/statements");
    invalid(call(s.student(), put(endpoint), Map.of("statements", Map.of())), "/statements");
    invalid(raw(s.student(), endpoint, "{\"statements\":{\"A\":null}}"), "/statements");
    invalid(raw(s.student(), endpoint, "{\"statements\":{\"A\":\"true\"}}"), "/statements");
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
            data(call(s.student(), put(endpoint), Map.of("text", " - ")), 200)
                .path("text")
                .asString())
        .isEqualTo("-");
    JsonNode saved = data(call(s.student(), put(endpoint), Map.of("text", "1,")), 200);
    assertThat(saved.path("text").asString()).isEqualTo("1,");
    for (String text : List.of("1-2", "1,,2", "--1", "abc", "12345", "", "  ")) {
      invalid(call(s.student(), put(endpoint), Map.of("text", text)), "/text");
    }
    invalid(raw(s.student(), endpoint, "{\"text\":12}"), "/text");
    String essay = answerPath(started, questionOfType(started, "ESSAY"));
    problem(call(s.student(), put(essay), Map.of("text", "12")), 422, "ANSWER_TYPE_UNSUPPORTED")
        .andExpect(jsonPath("$.detail").value("Loại câu hỏi này chưa hỗ trợ trả lời trực tuyến."));
    problem(clear(s.student(), essay), 422, "ANSWER_TYPE_UNSUPPORTED");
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
          call(s.student(), put(prefix + id), Map.of("selectedKey", "B")),
          404,
          "ATTEMPT_ITEM_NOT_FOUND");
      problem(clear(s.student(), prefix + id), 404, "ATTEMPT_ITEM_NOT_FOUND");
    }
    invalid(call(s.student(), put(prefix + s.question()), Map.of("text", "2")), "/text");
    problem(raw(s.student(), prefix + s.question(), "{"), 400, "INVALID_REQUEST");
    problem(
        raw(s.student(), prefix + s.question(), "{\"selectedKey\":\"B\",\"expectedVersion\":1}"),
        400,
        "INVALID_REQUEST");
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
    assertThat(answerCount(started)).isZero();
  }

  @Test
  void rejectsSaveAndClearAtDeadlineWithoutChangingRows() throws Exception {
    Scenario s = mixedQuestionScenario();
    JsonNode started = startAttempt(s);
    String endpoint = attemptPath(started) + "/answers/" + s.question();
    JsonNode saved = data(call(s.student(), put(endpoint), Map.of("selectedKey", "B")), 200);
    at(Instant.parse(started.path("deadline").asString()));
    problem(
        call(s.student(), put(endpoint), Map.of("selectedKey", "C")),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
    problem(clear(s.student(), endpoint), 409, "ATTEMPT_NOT_IN_PROGRESS");
    problem(
        call(
            s.student(),
            put(answerPath(started, questionOfType(started, "SHORT_ANSWER"))),
            Map.of("text", "1,")),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
    JsonNode expired = data(read(s.student(), attemptPath(started)), 200);
    assertThat(expired.path("status").asString()).isEqualTo("EXPIRED");
    assertThat(item(expired, s.question()).path("answer")).isEqualTo(saved);
    assertThat(answerCount(started)).isEqualTo(1);
  }

  private void assertDenied(Actor actor, Scenario s, JsonNode started, int status, String code)
      throws Exception {
    String path = attemptPath(started);
    String endpoint = path + "/answers/" + s.question();
    problem(read(actor, path), status, code);
    problem(call(actor, put(endpoint), Map.of("selectedKey", "B")), status, code);
    problem(clear(actor, endpoint), status, code);
  }

  private void invalid(ResultActions result, String field) throws Exception {
    problem(result, 422, "ANSWER_INVALID")
        .andExpect(jsonPath("$.errors[0].field").value(field))
        .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
  }

  private JsonNode saveAfterSignal(CountDownLatch go, Actor actor, String endpoint, String key)
      throws Exception {
    assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
    return data(call(actor, put(endpoint), Map.of("selectedKey", key)), 200);
  }

  private ResultActions raw(Actor actor, String path, String body) throws Exception {
    return mvc.perform(
        put(path)
            .with(jwtFor(actor))
            .header("X-Tenant-Id", actor.workspaceId())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions clear(Actor actor, String path) throws Exception {
    return mvc.perform(delete(path).with(jwtFor(actor)).header("X-Tenant-Id", actor.workspaceId()));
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
