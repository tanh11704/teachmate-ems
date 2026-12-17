package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ems.teachmate.assessment.application.port.out.QuestionExposureHistory;
import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

class AttemptScoringApiTests extends AttemptApiFixture {
  @Autowired QuestionExposureHistory exposures;
  @Autowired PlatformTransactionManager transactions;

  @Test
  void savesRawNormalizedAndVersionedScoreAndKeepsLockedFeedbackPrivate() throws Exception {
    Scenario scenario = scoringScenario("AFTER_WINDOW_CLOSE", "SCORE_AND_CORRECTNESS", false);
    JsonNode attempt = startNow(scenario);
    String id = attempt.path("attemptId").asString();
    String resultPath = PATH + "/" + id + "/result";
    String shortId = itemOfType(attempt, "SHORT_ANSWER").path("questionId").asString();
    String trueFalseId = itemOfType(attempt, "TRUE_FALSE").path("questionId").asString();
    save(scenario, id, shortId, Map.of("text", "02", "expectedVersion", 0));
    save(
        scenario,
        id,
        trueFalseId,
        Map.of("statements", Map.of("A", true, "B", false), "expectedVersion", 0));
    save(scenario, id, scenario.question(), Map.of("selectedKey", "A", "expectedVersion", 0));
    problem(read(scenario.student(), resultPath), 409, "ATTEMPT_NOT_SUBMITTED");

    UUID submissionKey = UUID.randomUUID();
    Map<String, Integer> versions = Map.of(shortId, 1, trueFalseId, 1, scenario.question(), 1);
    data(submit(scenario, id, submissionKey, versions), 200);
    data(submit(scenario, id, submissionKey, versions), 200);

    UUID attemptId = UUID.fromString(id);
    UUID workspace = scenario.teacher().workspaceId();
    assertThat(
            jdbc.queryForList(
                "SELECT ruleset FROM attempt.attempt_scores WHERE workspace_id=? AND attempt_id=? AND score_version=1",
                String.class,
                workspace,
                attemptId))
        .containsExactly("AUTO_V1");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM attempt.attempt_scores WHERE attempt_id=?",
                Integer.class,
                attemptId))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForMap(
                """
        SELECT raw_answer->>'text' AS raw, normalized_answer AS normalized, outcome
        FROM attempt.attempt_item_results WHERE workspace_id=? AND attempt_id=? AND question_id=?
        """,
                workspace,
                attemptId,
                UUID.fromString(shortId)))
        .containsEntry("raw", "02")
        .containsEntry("normalized", "2")
        .containsEntry("outcome", "CORRECT");

    JsonNode event =
        json.readTree(
                jdbc.queryForObject(
                    "SELECT payload::text FROM platform.domain_event_outbox WHERE aggregate_id=? AND event_type='attempt.scored'",
                    String.class,
                    attemptId))
            .path("payload");
    assertThat(event.path("scoreVersion").asInt()).isEqualTo(1);
    assertThat(event.path("itemResults").size()).isEqualTo(4);
    assertThat(event.toString())
        .doesNotContain("correctAnswer", "rawAnswer", "normalizedAnswer", "studentId");
    assertOutcome(workspace, attemptId, trueFalseId, "INCORRECT");
    assertOutcome(workspace, attemptId, shortId, "CORRECT");

    TenantContext scope = new TenantContext(workspace, scenario.student().id(), "tm67-history");
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            transaction -> {
              exposures.recordOutcome(
                  scope, attemptId, UUID.fromString(shortId), ExposureOutcome.INCORRECT, NOW);
              exposures.recordOutcome(
                  scope,
                  attemptId,
                  UUID.fromString(shortId),
                  ExposureOutcome.INCORRECT,
                  NOW.minusSeconds(1));
            });
    assertOutcome(workspace, attemptId, shortId, "CORRECT");

    JsonNode locked = data(read(scenario.student(), resultPath), 200);
    assertLocked(locked, "NOT_RELEASED");
    assertThat(locked.path("submittedAt").asString()).isEqualTo(NOW.toString());
    problem(read(member("STUDENT"), resultPath), 404, "ATTEMPT_NOT_FOUND");
    at(NOW.plusSeconds(600));
    JsonNode released = data(read(scenario.student(), resultPath), 200);
    assertThat(released.path("score").path("total").asDouble()).isEqualTo(4.5);
    assertThat(itemOfType(released, "TRUE_FALSE").path("outcome").asString())
        .isEqualTo("PARTIALLY_CORRECT");
    assertThat(released.toString())
        .doesNotContain(
            "correctAnswer", "normalizedAnswer", "ruleset", "gradingGuide", "explanation");
  }

  @Test
  void scoreOnlyOpensAfterFinalSubmissionAndAlreadyGraded() throws Exception {
    Scenario scenario = scoringScenario("AFTER_FINAL_SUBMISSION", "SCORE_ONLY", false);
    String id = startNow(scenario).path("attemptId").asString();
    data(submit(scenario, id, UUID.randomUUID(), Map.of()), 200);
    JsonNode result = data(read(scenario.student(), PATH + "/" + id + "/result"), 200);
    assertThat(result.path("feedback").path("available").asBoolean()).isTrue();
    assertThat(result.path("score").path("total").asDouble()).isZero();
    assertThat(result.has("items")).isFalse();
    problem(
        call(scenario.teacher(), post(assignmentPath(scenario) + "/feedback-release"), Map.of()),
        409,
        "FEEDBACK_RELEASE_NOT_MANUAL");
  }

  @Test
  void pendingEssayAndUnsafeShortAnswerKeepReceiptButNoFinalScore() throws Exception {
    Scenario scenario = scoringScenario("AFTER_WINDOW_CLOSE", "FULL_EXPLANATION", true);
    JsonNode attempt = startNow(scenario);
    String id = attempt.path("attemptId").asString();
    String shortId = itemOfType(attempt, "SHORT_ANSWER").path("questionId").asString();
    String essayId = itemOfType(attempt, "ESSAY").path("questionId").asString();
    save(scenario, id, shortId, Map.of("text", "1,", "expectedVersion", 0));
    data(submit(scenario, id, UUID.randomUUID(), Map.of(shortId, 1)), 200);
    at(NOW.plusSeconds(600));
    JsonNode student = data(read(scenario.student(), PATH + "/" + id + "/result"), 200);
    assertLocked(student, "PENDING_MANUAL_REVIEW");
    assertThat(student.path("scoringStatus").asString()).isEqualTo("PENDING_MANUAL_REVIEW");
    assertThat(student.path("submittedAt").asString()).isEqualTo(NOW.toString());

    JsonNode teacher =
        data(read(scenario.teacher(), assignmentPath(scenario) + "/results/" + id), 200);
    assertThat(teacher.path("finalScore").isNull()).isTrue();
    JsonNode essay = itemOfType(teacher, "ESSAY");
    assertThat(essay.path("outcome").asString()).isEqualTo("PENDING_MANUAL_REVIEW");
    assertThat(essay.path("gradingGuide").asString()).isEqualTo("Chấm theo từng bước.");
    assertThat(essay.path("correctAnswer").isNull()).isTrue();
    JsonNode shortAnswer = itemOfType(teacher, "SHORT_ANSWER");
    assertThat(shortAnswer.path("outcome").asString()).isEqualTo("PENDING_MANUAL_REVIEW");
    assertThat(shortAnswer.path("rawAnswer").path("text").asString()).isEqualTo("1,");
    assertThat(shortAnswer.path("score").isNull()).isTrue();

    for (String question : List.of(essayId, shortId)) {
      assertThat(
              jdbc.queryForMap(
                  """
          SELECT outcome, outcome_recorded_at FROM assessment.question_exposures
          WHERE workspace_id=? AND attempt_id=? AND question_id=?
          """,
                  scenario.teacher().workspaceId(),
                  UUID.fromString(id),
                  UUID.fromString(question)))
          .containsEntry("outcome", null)
          .containsEntry("outcome_recorded_at", null);
    }
  }

  @Test
  void manualReleaseIsAuditedAndIdempotentAndFullFeedbackOnlyShowsCorrectAnswers()
      throws Exception {
    Scenario scenario = scoringScenario("MANUAL_RELEASE", "FULL_EXPLANATION", false);
    JsonNode attempt = startNow(scenario);
    String id = attempt.path("attemptId").asString();
    String resultPath = PATH + "/" + id + "/result";
    String assignment = assignmentPath(scenario);
    String shortId = itemOfType(attempt, "SHORT_ANSWER").path("questionId").asString();
    save(scenario, id, shortId, Map.of("text", "02", "expectedVersion", 0));
    data(submit(scenario, id, UUID.randomUUID(), Map.of(shortId, 1)), 200);

    Actor reviewer = member("REVIEWER");
    jdbc.update(
        """
        INSERT INTO identity.memberships(id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, 'REVIEWER', 'ACTIVE')
        """,
        UUID.randomUUID(),
        reviewer.id(),
        scenario.teacher().workspaceId());
    Actor inScope = new Actor(reviewer.id(), scenario.teacher().workspaceId());
    JsonNode listing = data(read(inScope, assignment + "/results"), 200);
    assertThat(listing.path("attempts").size()).isEqualTo(1);
    assertThat(listing.path("attempts").get(0).path("attemptId").asString()).isEqualTo(id);
    JsonNode grader = data(read(inScope, assignment + "/results/" + id), 200);
    JsonNode graderShort = itemOfType(grader, "SHORT_ANSWER");
    assertThat(graderShort.path("normalizedAnswer").asString()).isEqualTo("2");
    assertThat(graderShort.path("correctAnswer").path("text").asString()).isEqualTo("2");
    read(reviewer, assignment + "/results").andExpect(status().isNotFound());
    read(scenario.student(), assignment + "/results").andExpect(status().isForbidden());
    call(inScope, post(assignment + "/feedback-release"), Map.of())
        .andExpect(status().isForbidden());
    read(inScope, assignment + "/results/" + UUID.randomUUID()).andExpect(status().isNotFound());

    assertLocked(data(read(scenario.student(), resultPath), 200), "NOT_RELEASED");
    at(NOW.plusSeconds(600));
    assertLocked(data(read(scenario.student(), resultPath), 200), "NOT_RELEASED");
    JsonNode release =
        data(call(scenario.teacher(), post(assignment + "/feedback-release"), Map.of()), 201);
    assertThat(release.path("releasedAt").asString()).isEqualTo(NOW.plusSeconds(600).toString());
    assertThat(release.path("releasedBy").asString()).isEqualTo(scenario.teacher().id().toString());
    at(NOW.plusSeconds(610));
    assertThat(
            data(call(scenario.teacher(), post(assignment + "/feedback-release"), Map.of()), 200))
        .isEqualTo(release);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.audit_trail WHERE tenant_id=? AND actor_account_id=?
        AND target_id=? AND action='ATTEMPT_FEEDBACK_RELEASED'
        """,
                Integer.class,
                scenario.teacher().workspaceId(),
                scenario.teacher().id(),
                scenario.assignmentId().toString()))
        .isEqualTo(1);

    JsonNode full = data(read(scenario.student(), resultPath), 200);
    assertThat(
            itemOfType(full, "MULTIPLE_CHOICE").path("correctAnswer").path("choiceKey").asString())
        .isEqualTo("A");
    assertThat(
            itemOfType(full, "TRUE_FALSE")
                .path("correctAnswer")
                .path("statements")
                .path("A")
                .asBoolean())
        .isTrue();
    assertThat(itemOfType(full, "SHORT_ANSWER").path("correctAnswer").path("text").asString())
        .isEqualTo("2");
    assertThat(full.toString())
        .doesNotContain("normalizedAnswer", "ruleset", "gradingGuide", "rubric", "explanation");
  }

  private JsonNode startNow(Scenario scenario) throws Exception {
    at(NOW);
    return data(start(scenario.student(), scenario.assignmentId()), 201);
  }

  private void save(Scenario scenario, String attempt, String question, Map<String, Object> answer)
      throws Exception {
    data(call(scenario.student(), put(PATH + "/" + attempt + "/answers/" + question), answer), 200);
  }

  private ResultActions submit(
      Scenario scenario, String attempt, UUID key, Map<String, Integer> versions) throws Exception {
    return call(
        scenario.student(),
        post(PATH + "/" + attempt + "/submit").header("Idempotency-Key", key),
        Map.of("answerVersions", versions));
  }

  private void assertOutcome(UUID workspace, UUID attempt, String question, String expected) {
    assertThat(
            jdbc.queryForObject(
                """
        SELECT outcome FROM assessment.question_exposures
        WHERE workspace_id=? AND attempt_id=? AND question_id=? AND outcome_recorded_at=?
        """,
                String.class,
                workspace,
                attempt,
                UUID.fromString(question),
                OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC)))
        .isEqualTo(expected);
  }

  private static void assertLocked(JsonNode result, String reason) {
    assertThat(result.path("feedback").path("available").asBoolean()).isFalse();
    assertThat(result.path("feedback").path("lockedReason").asString()).isEqualTo(reason);
    assertThat(result.toString())
        .doesNotContain("\"score\"", "\"items\"", "correctAnswer", "gradingGuide", "explanation");
  }

  private static String assignmentPath(Scenario scenario) {
    return scenario.assessmentPath() + "/assignments/" + scenario.assignmentId();
  }

  private static JsonNode itemOfType(JsonNode result, String type) {
    for (JsonNode item : result.path("items")) {
      if (item.path("type").asString().equals(type)) return item;
    }
    throw new AssertionError("Missing item of type " + type);
  }
}
