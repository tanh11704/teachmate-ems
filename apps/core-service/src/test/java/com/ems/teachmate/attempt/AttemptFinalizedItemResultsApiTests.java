package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.ems.teachmate.attempt.application.port.in.FinalizedItemResults;
import com.ems.teachmate.attempt.application.query.FinalizedItemResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = "teachmate.question.statistics.min-sample-size=1")
class AttemptFinalizedItemResultsApiTests extends AttemptApiFixture {
  @Autowired FinalizedItemResults finalized;

  @Test
  void readsPinnedOfficialItemScoresWithoutFreeTextOrAnswerKeys() throws Exception {
    Scenario scenario = mixedScoringScenario();
    JsonNode attempt = submitMixedAnswers(scenario);
    UUID attemptId = UUID.fromString(attempt.path("attemptId").asString());
    UUID choiceId = UUID.fromString(scenario.question());
    UUID statementsId = UUID.fromString(questionOfType(attempt, "TRUE_FALSE"));
    UUID shortId = UUID.fromString(questionOfType(attempt, "SHORT_ANSWER"));
    UUID essayId = UUID.fromString(questionOfType(attempt, "ESSAY"));

    List<FinalizedItemResult> rows = results(scenario);
    assertThat(rows)
        .hasSize(5)
        .allSatisfy(
            row -> {
              assertThat(row.attemptId()).isEqualTo(attemptId);
              assertThat(row.questionVersion()).isEqualTo(2);
              assertThat(row.scoreVersion()).isEqualTo(1);
              assertThat(row.finalizedAt()).isEqualTo(NOW);
              assertThat(row.maxScore()).isEqualByComparingTo("2.00");
              assertThat(json.valueToTree(row).propertyNames())
                  .containsExactlyInAnyOrder(
                      "attemptId",
                      "questionId",
                      "questionVersion",
                      "choiceKey",
                      "statements",
                      "correct",
                      "score",
                      "maxScore",
                      "eligible",
                      "finalizedAt",
                      "scoreVersion");
            });
    assertThat(item(rows, choiceId))
        .isEqualTo(row(attemptId, choiceId, "A", Map.of(), true, "2.00", true));
    assertThat(item(rows, statementsId))
        .isEqualTo(
            row(attemptId, statementsId, null, Map.of("A", true, "B", false), false, "0.50", true));
    assertThat(item(rows, shortId))
        .isEqualTo(row(attemptId, shortId, null, Map.of(), true, "2.00", true));
    assertThat(item(rows, essayId))
        .isEqualTo(row(attemptId, essayId, null, Map.of(), false, null, false));
    assertThat(rows)
        .filteredOn(
            row -> !List.of(choiceId, statementsId, shortId, essayId).contains(row.questionId()))
        .singleElement()
        .satisfies(
            unanswered ->
                assertThat(unanswered)
                    .isEqualTo(
                        row(
                            attemptId,
                            unanswered.questionId(),
                            null,
                            Map.of(),
                            false,
                            "0.00",
                            true)));
    assertThat(json.writeValueAsString(rows)).doesNotContain("\"02\"");

    JsonNode statistics = connectedStatistics(scenario, scenario.publicationId());
    assertThat(statistics.path("attemptSampleSize").asInt()).isEqualTo(1);
    assertThat(statistics.path("items").size()).isEqualTo(5);
    assertThat(reportedItem(statistics, choiceId).path("question").path("questionVersion").asInt())
        .isEqualTo(2);
    assertThat(reportedItem(statistics, choiceId).path("correctRate").asDouble()).isEqualTo(1);
    assertThat(reportedItem(statistics, shortId).path("sampleSize").asInt()).isEqualTo(1);
    assertThat(reportedItem(statistics, shortId).path("distribution").isNull()).isTrue();
    assertThat(reportedItem(statistics, essayId).path("sampleSize").asInt(-1)).isZero();
    assertThat(reportedItem(statistics, essayId).path("distribution").isNull()).isTrue();
    JsonNode statementA =
        reportedItem(statistics, statementsId)
            .path("distribution")
            .path("statements")
            .valueStream()
            .filter(row -> row.path("option").path("optionId").asString().equals("A"))
            .findFirst()
            .orElseThrow();
    assertThat(statementA.path("trueCount").asInt()).isEqualTo(1);
  }

  @Test
  void scopesResultsByWorkspaceAssessmentAndExactPublication() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    data(submit(scenario.student(), attempt, UUID.randomUUID(), Map.of()), 200);
    UUID workspace = scenario.teacher().workspaceId();
    UUID assessment = scenario.assessmentId();
    UUID publication = scenario.publicationId();
    UUID republished = UUID.randomUUID();
    revise(scenario, 1, "Ôn tập phân số lần hai", 1, 0, "SCORE_AND_CORRECTNESS", 200);
    publish(scenario, republished, 2, 1, 201);

    assertThat(finalized.findLatestForPublication(workspace, assessment, publication))
        .extracting(FinalizedItemResult::attemptId)
        .containsExactly(UUID.fromString(attempt));
    assertThat(finalized.findLatestForPublication(workspace, assessment, republished)).isEmpty();
    assertThat(finalized.findLatestForPublication(workspace, assessment, UUID.randomUUID()))
        .isEmpty();
    assertThat(finalized.findLatestForPublication(workspace, UUID.randomUUID(), publication))
        .isEmpty();
    assertThat(
            finalized.findLatestForPublication(
                member("TEACHER").workspaceId(), assessment, publication))
        .isEmpty();

    assertThat(connectedStatistics(scenario, publication).path("attemptSampleSize").asInt())
        .isEqualTo(1);
    JsonNode empty = connectedStatistics(scenario, republished);
    assertThat(empty.path("attemptSampleSize").asInt(-1)).isZero();
    assertThat(empty.path("items").size()).isEqualTo(1);
    assertThat(empty.path("items").get(0).path("sampleSize").asInt(-1)).isZero();
  }

  @Test
  void readsOnlyTheReplacementRevisionIncludingNewlyPendingItems() throws Exception {
    Scenario scenario = mixedScoringScenario();
    JsonNode attempt = submitMixedAnswers(scenario);
    UUID attemptId = UUID.fromString(attempt.path("attemptId").asString());
    UUID choiceId = UUID.fromString(scenario.question());
    UUID statementsId = UUID.fromString(questionOfType(attempt, "TRUE_FALSE"));
    UUID shortId = UUID.fromString(questionOfType(attempt, "SHORT_ANSWER"));
    List<FinalizedItemResult> original = results(scenario);
    assertThat(item(original, choiceId).choiceKey()).isEqualTo("A");
    assertThat(item(original, shortId).eligible()).isTrue();
    JsonNode originalStatistics = connectedStatistics(scenario, scenario.publicationId());
    assertThat(choiceCounts(originalStatistics, choiceId))
        .containsExactlyInAnyOrderEntriesOf(Map.of("A", 1, "B", 0, "C", 0, "D", 0));
    assertThat(reportedItem(originalStatistics, shortId).path("sampleSize").asInt()).isEqualTo(1);

    Instant replacementTime = NOW.plusSeconds(30);
    appendReplacement(scenario.teacher().workspaceId(), attemptId, choiceId, replacementTime);

    List<FinalizedItemResult> rows = results(scenario);
    assertThat(rows)
        .extracting(FinalizedItemResult::questionId)
        .containsExactlyElementsOf(original.stream().map(FinalizedItemResult::questionId).toList());
    assertThat(rows)
        .allSatisfy(
            row -> {
              assertThat(row.scoreVersion()).isEqualTo(2);
              assertThat(row.finalizedAt()).isEqualTo(replacementTime);
            });
    FinalizedItemResult choice = item(rows, choiceId);
    assertThat(choice.choiceKey()).isEqualTo("B");
    assertThat(choice.correct()).isFalse();
    assertThat(choice.eligible()).isTrue();
    assertThat(choice.score()).isEqualByComparingTo("0.00");
    assertThat(item(rows, statementsId).statements())
        .containsExactlyInAnyOrderEntriesOf(Map.of("A", true, "B", false));
    FinalizedItemResult shortAnswer = item(rows, shortId);
    assertThat(shortAnswer.eligible()).isFalse();
    assertThat(shortAnswer.score()).isNull();

    JsonNode replacementStatistics = connectedStatistics(scenario, scenario.publicationId());
    assertThat(replacementStatistics.path("attemptSampleSize").asInt()).isEqualTo(1);
    assertThat(choiceCounts(replacementStatistics, choiceId))
        .containsExactlyInAnyOrderEntriesOf(Map.of("A", 0, "B", 1, "C", 0, "D", 0));
    assertThat(reportedItem(replacementStatistics, shortId).path("sampleSize").asInt(-1)).isZero();
  }

  @Test
  void reportRejectsForeignTeacherAndStudentInOwningWorkspace() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    save(scenario, attempt, scenario.question(), Map.of("selectedKey", "A", "expectedVersion", 0));
    data(
        submit(scenario.student(), attempt, UUID.randomUUID(), Map.of(scenario.question(), 1)),
        200);
    UUID workspace = scenario.teacher().workspaceId();
    Actor student = new Actor(scenario.student().id(), workspace);
    jdbc.update(
        """
        INSERT INTO identity.memberships(id, account_id, workspace_id, role, status)
        VALUES (?, ?, ?, 'STUDENT', 'ACTIVE') ON CONFLICT DO NOTHING
        """,
        UUID.randomUUID(),
        student.id(),
        workspace);
    String path = reportPath(scenario, scenario.publicationId());

    assertThat(
            connectedStatistics(scenario, scenario.publicationId())
                .path("attemptSampleSize")
                .asInt())
        .isEqualTo(1);
    JsonNode foreign = envelope(read(member("TEACHER"), path), 404);
    assertThat(foreign.path("code").asString()).isEqualTo("ASSESSMENT_NOT_FOUND");
    JsonNode forbidden = envelope(read(student, path), 403);
    for (JsonNode error : List.of(foreign, forbidden)) {
      assertThat(error.has("data")).isFalse();
      assertThat(error.findValues("statistics")).isEmpty();
    }
  }

  @Test
  void skipsHistoricalSubmissionsWithoutScoresAndUnsubmittedAttempts() throws Exception {
    Actor peer = member("STUDENT");
    Scenario scenario = scenarioWithPeer(peer);
    UUID workspace = scenario.teacher().workspaceId();
    UUID historicalAttempt = UUID.fromString(started(scenario));
    data(start(peer, scenario.assignmentId()), 201);
    jdbc.update(
        "UPDATE attempt.attempts SET status='SUBMITTED' WHERE workspace_id=? AND id=?",
        workspace,
        historicalAttempt);
    jdbc.update(
        """
        INSERT INTO attempt.submission_receipts
            (workspace_id, attempt_id, idempotency_key, payload_hash, submitted_at, correlation_id)
        VALUES (?, ?, ?, repeat('0', 64), ?, 'tm207-historical')
        """,
        workspace,
        historicalAttempt,
        UUID.randomUUID(),
        NOW.atOffset(ZoneOffset.UTC));

    assertThat(results(scenario)).isEmpty();
  }

  private Scenario mixedScoringScenario() throws Exception {
    return scoringScenario("AFTER_WINDOW_CLOSE", "SCORE_AND_CORRECTNESS", true);
  }

  private JsonNode submitMixedAnswers(Scenario scenario) throws Exception {
    at(NOW);
    JsonNode attempt = data(start(scenario.student(), scenario.assignmentId()), 201);
    String id = attempt.path("attemptId").asString();
    String shortAnswer = questionOfType(attempt, "SHORT_ANSWER");
    String trueFalse = questionOfType(attempt, "TRUE_FALSE");
    save(scenario, id, scenario.question(), Map.of("selectedKey", "A", "expectedVersion", 0));
    save(
        scenario,
        id,
        trueFalse,
        Map.of("statements", Map.of("A", true, "B", false), "expectedVersion", 0));
    save(scenario, id, shortAnswer, Map.of("text", "02", "expectedVersion", 0));
    data(
        submit(
            scenario.student(),
            id,
            UUID.randomUUID(),
            Map.of(scenario.question(), 1, trueFalse, 1, shortAnswer, 1)),
        200);
    return attempt;
  }

  private void save(Scenario scenario, String attempt, String question, Map<String, Object> answer)
      throws Exception {
    data(call(scenario.student(), put(PATH + "/" + attempt + "/answers/" + question), answer), 200);
  }

  private List<FinalizedItemResult> results(Scenario scenario) {
    return finalized.findLatestForPublication(
        scenario.teacher().workspaceId(), scenario.assessmentId(), scenario.publicationId());
  }

  private JsonNode connectedStatistics(Scenario scenario, UUID publicationId) throws Exception {
    JsonNode report = data(read(scenario.teacher(), reportPath(scenario, publicationId)), 200);
    assertThat(report.path("dataSourceStatus").asString()).isEqualTo("CONNECTED");
    assertThat(report.path("assessmentId").asString())
        .isEqualTo(scenario.assessmentId().toString());
    assertThat(report.path("publicationId").asString()).isEqualTo(publicationId.toString());
    assertThat(report.toString())
        .doesNotContain(
            "\"02\"",
            "rawAnswer",
            "normalizedAnswer",
            "correctChoiceKey",
            "correctAnswer",
            "ruleset",
            "studentId",
            "attemptId",
            "gradingGuide",
            "gradingKey");
    JsonNode statistics = report.path("statistics");
    assertThat(statistics.isObject()).isTrue();
    return statistics;
  }

  private static String reportPath(Scenario scenario, UUID publicationId) {
    return scenario.assessmentPath() + "/publications/" + publicationId + "/item-analysis";
  }

  private static JsonNode reportedItem(JsonNode statistics, UUID questionId) {
    return statistics
        .path("items")
        .valueStream()
        .filter(
            row -> row.path("question").path("questionId").asString().equals(questionId.toString()))
        .findFirst()
        .orElseThrow();
  }

  private static Map<String, Integer> choiceCounts(JsonNode statistics, UUID questionId) {
    return reportedItem(statistics, questionId)
        .path("distribution")
        .path("choices")
        .valueStream()
        .collect(
            Collectors.toMap(
                row -> row.path("option").path("optionId").asString(),
                row -> row.path("count").asInt(-1)));
  }

  private void appendReplacement(UUID workspace, UUID attempt, UUID choice, Instant time) {
    jdbc.update(
        """
        INSERT INTO attempt.attempt_scores
            (workspace_id, attempt_id, score_version, ruleset, status, auto_score, max_score, scored_at)
        SELECT workspace_id, attempt_id, 2, ruleset, status, 0.50, max_score, ?
        FROM attempt.attempt_scores WHERE workspace_id=? AND attempt_id=? AND score_version=1
        """,
        time.atOffset(ZoneOffset.UTC),
        workspace,
        attempt);
    jdbc.update(
        """
        INSERT INTO attempt.attempt_item_results (
            workspace_id, attempt_id, score_version, question_id, question_version, position,
            question_type, raw_answer, normalized_answer, outcome, score, max_score)
        SELECT workspace_id, attempt_id, 2, question_id, question_version, position, question_type,
               CASE WHEN question_id=? THEN '{"selectedKey":"B"}'::jsonb
                    WHEN question_type='TRUE_FALSE' THEN '{"statements":{"A":true,"B":false,"C":null}}'::jsonb
                    ELSE raw_answer END,
               normalized_answer,
               CASE WHEN question_id=? THEN 'INCORRECT'
                    WHEN question_type='SHORT_ANSWER' THEN 'PENDING_MANUAL_REVIEW' ELSE outcome END,
               CASE WHEN question_id=? THEN 0 WHEN question_type='SHORT_ANSWER' THEN NULL ELSE score END,
               max_score
        FROM attempt.attempt_item_results WHERE workspace_id=? AND attempt_id=? AND score_version=1
        """,
        choice,
        choice,
        choice,
        workspace,
        attempt);
  }

  private static String questionOfType(JsonNode attempt, String type) {
    for (JsonNode item : attempt.path("items")) {
      if (item.path("type").asString().equals(type)) return item.path("questionId").asString();
    }
    throw new AssertionError("Missing item of type " + type);
  }

  private static FinalizedItemResult item(List<FinalizedItemResult> rows, UUID questionId) {
    return rows.stream()
        .filter(row -> row.questionId().equals(questionId))
        .findFirst()
        .orElseThrow();
  }

  private static FinalizedItemResult row(
      UUID attempt,
      UUID question,
      String choiceKey,
      Map<String, Boolean> statements,
      boolean correct,
      String score,
      boolean eligible) {
    return new FinalizedItemResult(
        attempt,
        question,
        2,
        choiceKey,
        statements,
        correct,
        score == null ? null : new BigDecimal(score),
        new BigDecimal("2.00"),
        eligible,
        NOW,
        1);
  }
}
