package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class AttemptRegradeApiTests extends AttemptApiFixture {
  private static final String REASON = "Sửa đáp án sau khi đối chiếu.";
  @MockitoSpyBean DomainEventPublisher events;

  @Test
  void teacherRegradeEndpointsSupportFeedbackPreviewConfirmationAndHistory() throws Exception {
    Scenario s = scoringScenario("AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", false);
    String attempt = submitted(s, "C");
    String assignment = assignmentPath(s);
    String reports = assignment + "/question-feedback";
    String history = assignment + "/regrades";
    assertThat(data(read(s.teacher(), reports), 200).path("feedback").size()).isZero();
    assertThat(data(read(s.teacher(), history), 200).path("regrades").size()).isZero();

    JsonNode report = reportQuestion(s, attempt, s.question());
    JsonNode listed = data(read(s.teacher(), reports), 200).path("feedback").get(0);
    assertThat(listed.path("feedbackId")).isEqualTo(report.path("feedbackId"));
    assertThat(listed.path("questionId").asString()).isEqualTo(s.question());
    assertThat(listed.path("status").asString()).isEqualTo("OPEN");
    assertThat(listed.path("student").path("accountId").asString())
        .isEqualTo(s.student().id().toString());
    assertThat(listed.path("position").asInt()).isPositive();

    correctedVersion(s);
    JsonNode preview = data(preview(s, s.question(), 3), 200);
    assertThat(preview.path("oldKey").path("choiceKey").asString()).isEqualTo("A");
    assertThat(preview.path("newKey").path("choiceKey").asString()).isEqualTo("C");
    JsonNode previewedAttempt = preview.path("attempts").get(0);
    assertThat(previewedAttempt.path("attemptId").asString()).isEqualTo(attempt);
    assertThat(previewedAttempt.path("oldScore").decimalValue()).isZero();
    assertThat(previewedAttempt.path("newScore").decimalValue()).isEqualByComparingTo("2");

    problem(regrade(s, s.question(), 3, " "), 422, "REGRADE_INVALID")
        .andExpect(jsonPath("$.errors[0].field").value("/reason"));
    JsonNode receipt = data(regrade(s, s.question(), 3, REASON), 201);
    assertThat(receipt.path("changedCount").asInt()).isEqualTo(1);
    JsonNode refreshed = data(read(s.teacher(), assignment + "/results"), 200);
    assertThat(refreshed.path("attempts").get(0).path("finalScore").decimalValue())
        .isEqualByComparingTo("2");
    assertThat(data(read(s.teacher(), history), 200).path("regrades").get(0).path("receipt"))
        .isEqualTo(receipt);
    JsonNode closed = data(read(s.teacher(), reports), 200).path("feedback").get(0);
    assertThat(closed.path("status").asString()).isEqualTo("RESOLVED");
    assertThat(closed.path("regradeId")).isEqualTo(receipt.path("regradeId"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"SCORE_ONLY", "SCORE_AND_CORRECTNESS", "FULL_EXPLANATION"})
  void studentResultEndpointsSupportFeedbackAndRegradedBadgeForEachDetailLevel(String level)
      throws Exception {
    Scenario s = scoringScenario("MANUAL_RELEASE", level, false);
    String attempt = submitted(s, "C");
    String resultPath = PATH + "/" + attempt + "/result";
    String reports = PATH + "/" + attempt + "/question-feedback";
    JsonNode locked = data(read(s.student(), resultPath), 200);
    assertThat(locked.path("feedback").path("available").asBoolean()).isFalse();
    assertThat(locked.has("items")).isFalse();
    assertThat(locked.has("regradedAt")).isFalse();

    data(call(s.teacher(), post(assignmentPath(s) + "/feedback-release"), Map.of()), 201);
    at(NOW.plusSeconds(601));
    JsonNode released = data(read(s.student(), resultPath), 200);
    assertThat(released.path("feedback").path("detailLevel").asString()).isEqualTo(level);
    assertThat(released.has("regradedAt")).isFalse();
    assertThat(data(read(s.student(), reports), 200).path("feedback").size()).isZero();

    boolean showsItems = !level.equals("SCORE_ONLY");
    JsonNode report = null;
    if (showsItems) {
      String questionId = item(released, s.question()).path("questionId").asString();
      report = reportQuestion(s, attempt, questionId);
      JsonNode listed = data(read(s.student(), reports), 200).path("feedback").get(0);
      assertThat(listed.path("questionId").asString()).isEqualTo(questionId);
      assertThat(listed.path("feedbackId")).isEqualTo(report.path("feedbackId"));
      assertThat(listed.path("status").asString()).isEqualTo("OPEN");
    } else {
      assertThat(released.has("items")).isFalse();
    }

    correctedVersion(s);
    JsonNode receipt = data(regrade(s, s.question(), 3, REASON), 201);
    JsonNode revised = data(read(s.student(), resultPath), 200);
    assertThat(revised.path("score").path("total").decimalValue()).isEqualByComparingTo("2");
    assertThat(revised.path("regradedAt").asString()).isEqualTo(NOW.plusSeconds(601).toString());
    assertThat(revised.has("items")).isEqualTo(showsItems);
    if (showsItems) {
      JsonNode closed = data(read(s.student(), reports), 200).path("feedback").get(0);
      assertThat(closed.path("feedbackId")).isEqualTo(report.path("feedbackId"));
      assertThat(closed.path("status").asString()).isEqualTo("RESOLVED");
      assertThat(closed.path("regradeId")).isEqualTo(receipt.path("regradeId"));
      JsonNode revisedItem = item(revised, s.question());
      assertThat(revisedItem.path("outcome").asString()).isEqualTo("CORRECT");
      assertThat(revisedItem.has("correctAnswer")).isEqualTo(level.equals("FULL_EXPLANATION"));
    } else {
      assertThat(data(read(s.student(), reports), 200).path("feedback").size()).isZero();
    }
  }

  @Test
  void previewShowsKeysAndImpactWithoutWriting() throws Exception {
    Scenario s = scoringScenario("AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", false);
    String attempt = submitted(s, "C");
    correctedVersion(s);
    List<Integer> before = mutationCounts(s);

    JsonNode preview = data(preview(s, s.question(), 3), 200);
    assertThat(preview.path("oldKey").path("choiceKey").asString()).isEqualTo("A");
    assertThat(preview.path("newKey").path("choiceKey").asString()).isEqualTo("C");
    assertThat(preview.path("changedCount").asInt()).isEqualTo(1);
    JsonNode row = preview.path("attempts").get(0);
    assertThat(row.path("attemptId").asString()).isEqualTo(attempt);
    assertThat(row.path("oldScore").decimalValue()).isZero();
    assertThat(row.path("newScore").decimalValue()).isEqualByComparingTo("2");
    assertThat(row.path("changed").asBoolean()).isTrue();
    assertThat(mutationCounts(s)).isEqualTo(before);
  }

  @Test
  void appendsScoresAuditsAndRefreshesResultsWhilePreservingOriginalRows() throws Exception {
    Scenario s = scoringScenario("AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", false);
    String attempt = submitted(s, "C");
    UUID attemptId = UUID.fromString(attempt);
    String pinnedContent =
        item(data(read(s.student(), PATH + "/" + attempt + "/result"), 200), s.question())
            .path("content")
            .asString();
    JsonNode feedback =
        data(
            call(
                s.student(),
                post(PATH + "/" + attempt + "/questions/" + s.question() + "/feedback"),
                Map.of("category", "WRONG_ANSWER_KEY", "comment", "Đáp án có thể là C.")),
            201);
    correctedVersion(s);
    List<String> original = immutableRows(s, attemptId);
    at(NOW.plusSeconds(1));

    JsonNode receipt = data(regrade(s, s.question(), 3, " " + REASON + " "), 201);
    assertThat(receipt.path("changedCount").asInt()).isEqualTo(1);
    assertThat(receipt.path("unchangedCount").asInt()).isZero();
    assertThat(receipt.path("reason").asString()).isEqualTo(REASON);
    UUID regradeId = UUID.fromString(receipt.path("regradeId").asString());
    assertThat(immutableRows(s, attemptId)).isEqualTo(original);
    assertThat(
            jdbc.queryForMap(
                """
        SELECT from_version, to_version, reason, corrected_by
        FROM questionbank.question_publication_corrections WHERE workspace_id = ? AND publication_id = ?
        """,
                s.teacher().workspaceId(),
                s.publicationId()))
        .containsAllEntriesOf(
            Map.of(
                "from_version",
                2,
                "to_version",
                3,
                "reason",
                REASON,
                "corrected_by",
                s.teacher().id()));
    assertThat(
            jdbc.queryForMap(
                """
        SELECT question_version, key_version, score_version FROM attempt.attempt_item_results
        WHERE attempt_id = ? AND score_version = 2 AND question_id = ?
        """,
                attemptId,
                UUID.fromString(s.question())))
        .containsAllEntriesOf(Map.of("question_version", 2, "key_version", 3, "score_version", 2));

    verifyAuditAndEvent(s, attemptId, regradeId);
    JsonNode notices = data(read(s.student(), "/api/v1/notifications"), 200);
    assertThat(notices.path("items").valueStream().map(row -> row.path("kind").asString()))
        .contains("RESULT");
    JsonNode history =
        data(read(s.teacher(), assignmentPath(s) + "/regrades"), 200).path("regrades").get(0);
    assertThat(history.path("receipt")).isEqualTo(receipt);
    JsonNode change = history.path("changes").get(0);
    assertThat(change.path("oldScore").decimalValue()).isZero();
    assertThat(change.path("newScore").decimalValue()).isEqualByComparingTo("2");
    assertThat(change.path("previousScoreVersion").asInt()).isEqualTo(1);
    assertThat(change.path("scoreVersion").asInt()).isEqualTo(2);

    JsonNode summaries = data(read(s.teacher(), assignmentPath(s) + "/results"), 200);
    assertThat(summaries.path("attempts").get(0).path("finalScore").decimalValue())
        .isEqualByComparingTo("2");
    JsonNode teacherItem =
        item(data(read(s.teacher(), assignmentPath(s) + "/results/" + attempt), 200), s.question());
    assertThat(teacherItem.path("correctAnswer").path("choiceKey").asString()).isEqualTo("C");
    assertThat(teacherItem.path("keyVersion").asInt()).isEqualTo(3);
    JsonNode result = data(read(s.student(), PATH + "/" + attempt + "/result"), 200);
    assertThat(result.path("score").path("total").decimalValue()).isEqualByComparingTo("2");
    assertThat(result.path("regradedAt").asString()).isEqualTo(NOW.plusSeconds(1).toString());
    assertThat(item(result, s.question()).path("content").asString()).isEqualTo(pinnedContent);
    assertThat(item(result, s.question()).path("correctAnswer").path("choiceKey").asString())
        .isEqualTo("C");
    assertThat(
            jdbc.queryForObject(
                """
        SELECT outcome FROM assessment.question_exposures WHERE workspace_id = ? AND attempt_id = ? AND question_id = ?
        """,
                String.class,
                s.teacher().workspaceId(),
                attemptId,
                UUID.fromString(s.question())))
        .isEqualTo("CORRECT");

    JsonNode resolved =
        data(read(s.student(), PATH + "/" + attempt + "/question-feedback"), 200)
            .path("feedback")
            .get(0);
    assertThat(resolved.path("feedbackId")).isEqualTo(feedback.path("feedbackId"));
    assertThat(resolved.path("status").asString()).isEqualTo("RESOLVED");
    assertThat(resolved.path("regradeId").asString()).isEqualTo(regradeId.toString());
  }

  @Test
  void concurrentRegradesAndRetriesShareTheOriginalReceiptAndSideEffects() throws Exception {
    Scenario s = scoringScenario("AFTER_FINAL_SUBMISSION", "SCORE_ONLY", false);
    String attempt = submitted(s, "C");
    correctedVersion(s);
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
      Future<ResultActions> first =
          threads.submit(
              () -> {
                await(start);
                return regrade(s, s.question(), 3, REASON);
              });
      Future<ResultActions> second =
          threads.submit(
              () -> {
                await(start);
                return regrade(s, s.question(), 3, REASON);
              });
      start.countDown();
      ResultActions a = first.get(10, TimeUnit.SECONDS);
      ResultActions b = second.get(10, TimeUnit.SECONDS);
      int statusA = a.andReturn().getResponse().getStatus();
      int statusB = b.andReturn().getResponse().getStatus();
      assertThat(List.of(statusA, statusB)).containsExactlyInAnyOrder(201, 200);
      JsonNode receipt = data(a, statusA);
      assertThat(data(b, statusB)).isEqualTo(receipt);
      List<Integer> beforeReplay = mutationCounts(s);
      assertThat(data(regrade(s, s.question(), 3, "Lý do khác"), 200)).isEqualTo(receipt);
      assertThat(mutationCounts(s)).isEqualTo(beforeReplay);
      assertThat(scoreVersions(attempt)).containsExactly(1, 2);
      assertThat(count(s, "SELECT count(*) FROM attempt.regrades WHERE workspace_id = ?"))
          .isEqualTo(1);
      assertThat(count(s, "SELECT count(*) FROM attempt.regrade_changes WHERE workspace_id = ?"))
          .isEqualTo(1);
      assertThat(
              count(
                  s,
                  "SELECT count(*) FROM platform.audit_trail WHERE tenant_id = ? AND action = 'ATTEMPT_REGRADED'"))
          .isEqualTo(1);
      assertThat(
              count(
                  s,
                  "SELECT count(*) FROM platform.domain_event_outbox WHERE tenant_id = ? AND event_type = 'attempt.regraded'"))
          .isEqualTo(1);
      assertThat(resultNotices(s)).isEqualTo(1);
    }
  }

  @Test
  void resultNoticesRespectReleaseWindowAndEmailAndInAppPreferences() throws Exception {
    Scenario locked = scoringScenario("MANUAL_RELEASE", "FULL_EXPLANATION", false);
    String attempt = submitted(locked, "C");
    correctedVersion(locked);
    data(regrade(locked, locked.question(), 3, REASON), 201);
    assertThat(resultNotices(locked)).isZero();
    assertThat(count(locked, "SELECT count(*) FROM attempt.regrade_changes WHERE workspace_id = ?"))
        .isEqualTo(1);
    assertThat(
            data(read(locked.student(), PATH + "/" + attempt + "/result"), 200).has("regradedAt"))
        .isFalse();
    data(call(locked.teacher(), post(assignmentPath(locked) + "/feedback-release"), Map.of()), 201);
    at(NOW.plusSeconds(601));
    JsonNode released = data(read(locked.student(), PATH + "/" + attempt + "/result"), 200);
    assertThat(released.path("score").path("total").decimalValue()).isEqualByComparingTo("2");
    assertThat(released.has("regradedAt")).isTrue();
    assertThat(resultNotices(locked)).isZero();

    at(NOW.minusSeconds(3600));
    Scenario open = scoringScenario("AFTER_FINAL_SUBMISSION", "SCORE_ONLY", false);
    String openAttempt = submitted(open, "C");
    correctedVersion(open);
    jdbc.update(
        """
        INSERT INTO notification.preferences(account_id, type, in_app, email, email_since)
        VALUES (?, 'RESULT', false, true, CURRENT_TIMESTAMP)
        """,
        open.student().id());
    data(regrade(open, open.question(), 3, REASON), 201);
    assertThat(resultNotices(open)).isEqualTo(1);
    assertThat(
            jdbc.queryForMap(
                """
        SELECT kind, title, body, email_status, attempts, in_app_visible
        FROM notification.notices WHERE workspace_id = ? AND recipient_id = ? AND kind = 'RESULT'
        """,
                open.teacher().workspaceId(),
                open.student().id()))
        .containsAllEntriesOf(
            Map.of(
                "kind",
                "RESULT",
                "title",
                "Điểm bài làm đã được cập nhật",
                "email_status",
                "SKIPPED",
                "attempts",
                0,
                "in_app_visible",
                false,
                "body",
                "Giáo viên đã chấm lại một câu hỏi trong bài làm của bạn. Mở trang kết quả để xem điểm mới."));
    JsonNode inbox = data(read(open.student(), "/api/v1/notifications"), 200);
    assertThat(inbox.path("items").valueStream().map(row -> row.path("kind").asString()))
        .doesNotContain("RESULT");
    JsonNode scoreOnly = data(read(open.student(), PATH + "/" + openAttempt + "/result"), 200);
    assertThat(scoreOnly.has("items")).isFalse();
  }

  @Test
  void onlySelectedAssignmentRegradesAndConcurrentNewSubmissionUsesPublicationCorrection()
      throws Exception {
    Scenario s = scoringScenario("AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", false);
    String selected = submitted(s, "C");
    Actor otherStudent = member("STUDENT");
    Actor nextStudent = member("STUDENT");
    UUID otherAssignment = otherAssignment(s, otherStudent, nextStudent);
    String other = startedWithAnswer(otherStudent, otherAssignment, s.question(), "C");
    data(submit(otherStudent, other, UUID.randomUUID(), Map.of(s.question(), 1)), 200);
    correctedVersion(s);

    DomainEventPublisher publisher = AopTestUtils.getUltimateTargetObject(events);
    CountDownLatch eventRecorded = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    doAnswer(
            invocation -> {
              invocation.callRealMethod();
              eventRecorded.countDown();
              await(release);
              return null;
            })
        .when(publisher)
        .publish(
            argThat(
                event ->
                    event.eventType().equals("attempt.regraded")
                        && event.aggregateId().equals(UUID.fromString(selected))));

    try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
      Future<ResultActions> grading = threads.submit(() -> regrade(s, s.question(), 3, REASON));
      Future<ResultActions> submission;
      String next;
      try {
        await(eventRecorded);
        next = startedWithAnswer(nextStudent, otherAssignment, s.question(), "C");
        submission =
            threads.submit(
                () -> submit(nextStudent, next, UUID.randomUUID(), Map.of(s.question(), 1)));
        Awaitility.await()
            .atMost(Duration.ofSeconds(5))
            .until(
                () ->
                    jdbc.queryForObject(
                        """
            SELECT EXISTS (
               SELECT 1 FROM pg_stat_activity WHERE datname = current_database()
                 AND wait_event_type = 'Lock' AND query LIKE '%pg_advisory_xact_lock_shared%'
            )
            """,
                        Boolean.class));
      } finally {
        release.countDown();
      }
      assertThat(data(grading.get(10, TimeUnit.SECONDS), 201).path("changedCount").asInt())
          .isEqualTo(1);
      data(submission.get(10, TimeUnit.SECONDS), 200);
      assertThat(scoreVersions(selected)).containsExactly(1, 2);
      assertThat(scoreVersions(other)).containsExactly(1);
      JsonNode historical = data(read(otherStudent, PATH + "/" + other + "/result"), 200);
      assertThat(item(historical, s.question()).path("correctAnswer").path("choiceKey").asString())
          .isEqualTo("A");
      assertThat(scoreVersions(next)).containsExactly(1);
      assertThat(
              jdbc.queryForMap(
                  """
          SELECT question_version, key_version, outcome FROM attempt.attempt_item_results
          WHERE attempt_id = ? AND question_id = ?
          """,
                  UUID.fromString(next),
                  UUID.fromString(s.question())))
          .containsAllEntriesOf(
              Map.of("question_version", 2, "key_version", 3, "outcome", "CORRECT"));
      assertThat(
              data(
                      call(
                          s.teacher(),
                          post(
                              s.assessmentPath() + "/assignments/" + otherAssignment + "/regrades"),
                          Map.of(
                              "questionId", s.question(), "correctedVersion", 3, "reason", REASON)),
                      201)
                  .path("changedCount")
                  .asInt())
          .isEqualTo(1);
      assertThat(scoreVersions(other)).containsExactly(1, 2);
      assertThat(scoreVersions(next)).containsExactly(1);
      assertThat(
              count(
                  s,
                  "SELECT count(*) FROM questionbank.question_publication_corrections WHERE workspace_id = ?"))
          .isEqualTo(1);
    }
  }

  @Test
  void rejectsOutOfScopeCallersAndInvalidOrInvisibleCorrectionsWithoutWrites() throws Exception {
    Scenario s = scoringScenario("AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", true);
    String attempt = submitted(s, "C");
    String essay =
        itemOfType(data(read(s.teacher(), assignmentPath(s) + "/results/" + attempt), 200), "ESSAY")
            .path("questionId")
            .asString();
    correctedVersion(s);
    reviseKey(s, s.question(), 3, "SHORT_ANSWER");
    reviseKey(s, essay, 2, "ESSAY");
    List<Integer> before = mutationCounts(s);

    for (String reason : List.of("   ", "a".repeat(501))) {
      problem(regrade(s, s.question(), 3, reason), 422, "REGRADE_INVALID")
          .andExpect(jsonPath("$.errors[0].field").value("/reason"));
    }
    for (int version : List.of(2, 99)) {
      problem(regrade(s, s.question(), version, REASON), 422, "REGRADE_VERSION_INVALID");
    }
    problem(preview(s, s.question(), 4), 422, "REGRADE_KEY_INCOMPATIBLE");
    problem(regrade(s, s.question(), 4, REASON), 422, "REGRADE_KEY_INCOMPATIBLE");
    problem(regrade(s, essay, 3, REASON), 422, "REGRADE_TYPE_UNSUPPORTED");
    problem(regrade(s, UUID.randomUUID().toString(), 3, REASON), 404, "REGRADE_QUESTION_NOT_FOUND");
    String regrades = assignmentPath(s) + "/regrades";
    String previews = assignmentPath(s) + "/regrade-previews";
    Map<String, Object> body =
        Map.of("questionId", s.question(), "correctedVersion", 3, "reason", REASON);
    call(member("TEACHER"), post(regrades), body).andExpect(status().isNotFound());
    call(s.student(), post(regrades), body).andExpect(status().isForbidden());
    jdbc.update(
        "UPDATE identity.memberships SET role = 'REVIEWER' WHERE account_id = ?", s.teacher().id());
    data(read(s.teacher(), regrades), 200);
    call(s.teacher(), post(previews), body).andExpect(status().isForbidden());
    call(s.teacher(), post(regrades), body).andExpect(status().isForbidden());
    jdbc.update(
        "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE account_id = ?",
        s.teacher().id());
    read(s.teacher(), regrades).andExpect(status().isForbidden());
    jdbc.update(
        "UPDATE identity.memberships SET role = 'TEACHER', status = 'ACTIVE' WHERE account_id = ?",
        s.teacher().id());

    // Create an inaccessible historical target while keeping the current question visible.
    Actor privateAuthor = member("TEACHER");
    jdbc.update(
        """
        INSERT INTO questionbank.question_revisions(workspace_id, question_id, version, snapshot)
        SELECT workspace_id, question_id, 5,
          snapshot || jsonb_build_object('version', 5, 'authorId', ?::text, 'visibility', 'PRIVATE')
        FROM questionbank.question_revisions WHERE workspace_id = ? AND question_id = ? AND version = 3
        """,
        privateAuthor.id().toString(),
        s.teacher().workspaceId(),
        UUID.fromString(s.question()));
    problem(preview(s, s.question(), 5), 404, "REGRADE_QUESTION_NOT_FOUND");
    problem(regrade(s, s.question(), 5, REASON), 404, "REGRADE_QUESTION_NOT_FOUND");
    assertThat(mutationCounts(s)).isEqualTo(before);
  }

  @Test
  void unchangedAttemptsCountInReceiptWithoutAppendingAScoreOrNotice() throws Exception {
    Scenario s = scoringScenario("AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", false);
    String attempt = submitted(s, "B");
    correctedVersion(s);
    JsonNode result = data(regrade(s, s.question(), 3, REASON), 201);
    assertThat(result.path("changedCount").asInt()).isZero();
    assertThat(result.path("unchangedCount").asInt()).isEqualTo(1);
    assertThat(scoreVersions(attempt)).containsExactly(1);
    assertThat(resultNotices(s)).isZero();
  }

  private void verifyAuditAndEvent(Scenario s, UUID attemptId, UUID regradeId) {
    JsonNode audit =
        json.readTree(
                jdbc.queryForObject(
                    """
        SELECT changes::text FROM platform.audit_trail
        WHERE tenant_id = ? AND actor_account_id = ? AND action = 'ATTEMPT_REGRADED'
          AND target_type = 'ASSESSMENT_ASSIGNMENT' AND target_id = ?
        """,
                    String.class,
                    s.teacher().workspaceId(),
                    s.teacher().id(),
                    s.assignmentId().toString()))
            .path("next");
    assertThat(audit.path("regradeId").asString()).isEqualTo(regradeId.toString());
    assertThat(audit.path("questionId").asString()).isEqualTo(s.question());
    assertThat(audit.path("fromVersion").asInt()).isEqualTo(2);
    assertThat(audit.path("toVersion").asInt()).isEqualTo(3);
    assertThat(audit.path("reason").asString()).isEqualTo(REASON);
    assertThat(audit.path("changedCount").asInt()).isEqualTo(1);
    JsonNode event =
        json.readTree(
            jdbc.queryForObject(
                """
        SELECT payload::text FROM platform.domain_event_outbox
        WHERE aggregate_id = ? AND event_type = 'attempt.regraded'
        """,
                String.class,
                attemptId));
    assertThat(event.path("schemaVersion").asInt()).isEqualTo(1);
    JsonNode payload = event.path("payload");
    assertThat(payload.path("attemptId").asString()).isEqualTo(attemptId.toString());
    assertThat(payload.path("oldScore").decimalValue()).isZero();
    assertThat(payload.path("newScore").decimalValue()).isEqualByComparingTo("2");
    assertThat(payload.path("reason").asString()).isEqualTo(REASON);
    assertThat(payload.path("actorId").asString()).isEqualTo(s.teacher().id().toString());
    assertThat(payload.path("regradeId").asString()).isEqualTo(regradeId.toString());
    assertThat(payload.path("questionId").asString()).isEqualTo(s.question());
    assertThat(payload.path("assignmentId").asString()).isEqualTo(s.assignmentId().toString());
    assertThat(payload.path("previousScoreVersion").asInt()).isEqualTo(1);
    assertThat(payload.path("scoreVersion").asInt()).isEqualTo(2);
    assertThat(payload.path("status").asString()).isEqualTo("GRADED");
    assertThat(payload.toString())
        .doesNotContain("studentId", "correctAnswer", "rawAnswer", "comment");
  }

  private List<String> immutableRows(Scenario s, UUID attemptId) {
    // Compare serialized row images in stable order, including original timestamps and raw answers.
    return jdbc.queryForList(
        """
        SELECT to_jsonb(t)::text FROM attempt.attempt_scores t WHERE attempt_id = ? AND score_version = 1
        UNION ALL
        SELECT to_jsonb(t)::text FROM attempt.attempt_item_results t WHERE attempt_id = ? AND score_version = 1
        UNION ALL
        SELECT to_jsonb(t)::text FROM questionbank.question_publications t WHERE workspace_id = ? AND assessment_id = ?
        ORDER BY 1
        """,
        String.class,
        attemptId,
        attemptId,
        s.teacher().workspaceId(),
        s.publicationId());
  }

  private List<Integer> mutationCounts(Scenario s) {
    return List.of(
        count(s, "SELECT count(*) FROM attempt.regrades WHERE workspace_id = ?"),
        count(s, "SELECT count(*) FROM attempt.regrade_changes WHERE workspace_id = ?"),
        count(s, "SELECT count(*) FROM attempt.attempt_scores WHERE workspace_id = ?"),
        count(
            s,
            "SELECT count(*) FROM questionbank.question_publication_corrections WHERE workspace_id = ?"),
        count(s, "SELECT count(*) FROM platform.audit_trail WHERE tenant_id = ?"),
        count(s, "SELECT count(*) FROM platform.domain_event_outbox WHERE tenant_id = ?"),
        resultNotices(s));
  }

  private int resultNotices(Scenario s) {
    return jdbc.queryForObject(
        """
        SELECT count(*) FROM notification.notices WHERE workspace_id = ? AND recipient_id = ? AND kind = 'RESULT'
        """,
        Integer.class,
        s.teacher().workspaceId(),
        s.student().id());
  }

  private int count(Scenario s, String sql) {
    return jdbc.queryForObject(sql, Integer.class, s.teacher().workspaceId());
  }

  private List<Integer> scoreVersions(String attempt) {
    return jdbc.queryForList(
        "SELECT score_version FROM attempt.attempt_scores WHERE attempt_id = ? ORDER BY 1",
        Integer.class,
        UUID.fromString(attempt));
  }

  private ResultActions preview(Scenario s, String question, int version) throws Exception {
    return call(
        s.teacher(),
        post(assignmentPath(s) + "/regrade-previews"),
        Map.of("questionId", question, "correctedVersion", version));
  }

  private ResultActions regrade(Scenario s, String question, int version, String reason)
      throws Exception {
    return call(
        s.teacher(),
        post(assignmentPath(s) + "/regrades"),
        Map.of("questionId", question, "correctedVersion", version, "reason", reason));
  }

  private String submitted(Scenario s, String choice) throws Exception {
    at(NOW);
    String attempt = startedWithAnswer(s.student(), s.assignmentId(), s.question(), choice);
    data(submit(s.student(), attempt, UUID.randomUUID(), Map.of(s.question(), 1)), 200);
    return attempt;
  }

  private String startedWithAnswer(Actor student, UUID assignment, String question, String choice)
      throws Exception {
    String attempt = data(start(student, assignment), 201).path("attemptId").asString();
    data(
        call(
            student,
            put(PATH + "/" + attempt + "/answers/" + question),
            Map.of("selectedKey", choice, "expectedVersion", 0)),
        200);
    return attempt;
  }

  private UUID otherAssignment(Scenario s, Actor otherStudent, Actor nextStudent) throws Exception {
    JsonNode classroom =
        data(
            call(
                s.teacher(),
                post("/api/v1/classrooms").header("Idempotency-Key", UUID.randomUUID()),
                Map.of("name", "Lớp Toán B", "subject", "Toán")),
            201);
    String classroomId = classroom.path("id").asString();
    for (Actor student : List.of(otherStudent, nextStudent)) {
      data(
          call(
              student,
              post("/api/v1/classrooms/join"),
              Map.of("classroomId", classroomId, "code", classroom.path("joinCode").asString())),
          200);
    }
    UUID id = UUID.randomUUID();
    at(NOW.minusSeconds(3600));
    data(
        call(
            s.teacher(),
            put(s.assessmentPath() + "/assignments/" + id),
            Map.of(
                "publicationId",
                s.publicationId(),
                "classroomId",
                classroomId,
                "targetType",
                "CLASSROOM",
                "opensAt",
                NOW.minusSeconds(10),
                "closesAt",
                NOW.plusSeconds(600))),
        201);
    at(NOW);
    return id;
  }

  private void correctedVersion(Scenario s) throws Exception {
    reviseKey(s, s.question(), 2, "MULTIPLE_CHOICE");
  }

  private JsonNode reportQuestion(Scenario s, String attempt, String questionId) throws Exception {
    return data(
        call(
            s.student(),
            post(PATH + "/" + attempt + "/questions/" + questionId + "/feedback"),
            Map.of("category", "WRONG_ANSWER_KEY", "comment", "Đáp án có thể là C.")),
        201);
  }

  private void reviseKey(Scenario s, String question, int version, String type) throws Exception {
    Map<String, Object> body =
        new HashMap<>(
            Map.of(
                "content",
                "Nội dung mới trong ngân hàng.",
                "type",
                type,
                "subject",
                "Toán",
                "expectedTimeSeconds",
                60,
                "cognitiveLevel",
                "NHAN_BIET",
                "conceptIds",
                List.of(s.concept()),
                "expectedVersion",
                version));
    switch (type) {
      case "MULTIPLE_CHOICE" ->
          body.put(
              "answerItems",
              List.of(
                  Map.of("itemKey", "A", "content", "1/2", "correct", false),
                  Map.of("itemKey", "B", "content", "1/3", "correct", false),
                  Map.of("itemKey", "C", "content", "1/4", "correct", true),
                  Map.of("itemKey", "D", "content", "1/5", "correct", false)));
      case "SHORT_ANSWER" -> {
        body.put("shortAnswer", "2");
        body.put("shortAnswerMaxLength", 4);
      }
      case "ESSAY" -> body.put("gradingGuide", "Hướng dẫn chấm mới.");
      default -> throw new IllegalArgumentException(type);
    }
    assertThat(
            data(call(s.teacher(), patch("/api/v1/questions/" + question), body), 200)
                .path("version")
                .asInt())
        .isEqualTo(version + 1);
  }

  private static JsonNode item(JsonNode result, String question) {
    return result
        .path("items")
        .valueStream()
        .filter(row -> row.path("questionId").asString().equals(question))
        .findFirst()
        .orElseThrow();
  }

  private static JsonNode itemOfType(JsonNode result, String type) {
    return result
        .path("items")
        .valueStream()
        .filter(row -> row.path("type").asString().equals(type))
        .findFirst()
        .orElseThrow();
  }

  private static String assignmentPath(Scenario s) {
    return s.assessmentPath() + "/assignments/" + s.assignmentId();
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new AssertionError(interrupted);
    }
  }
}
