package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.ems.teachmate.attempt.application.port.in.QuestionUsageRecorder;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

class AttemptQuestionUsageIntegrationTests extends AttemptApiFixture {
  @Autowired QuestionUsageRecorder usage;
  @Autowired PlatformTransactionManager transactions;

  @Test
  void distinguishesOpeningFromAnsweringWithoutCountingSnapshotReadsOrDrafts() throws Exception {
    Scenario s = mixedQuestionScenario();
    UUID workspace = s.teacher().workspaceId();
    JsonNode started = start(s);
    UUID attempt = UUID.fromString(started.path("attemptId").asString());
    QuestionVersionRef opened = new QuestionVersionRef(UUID.fromString(s.question()), 2);
    QuestionVersionRef answered = shortAnswer(started, 2);
    String root = PATH + "/" + attempt;

    data(read(s.student(), root), 200);
    assertCounts(s, opened, 0, 0);
    String draft = root + "/answers/" + opened.questionId();
    JsonNode saved =
        data(call(s.student(), put(draft), Map.of("selectedKey", "B", "expectedVersion", 0)), 200);
    assertCounts(s, opened, 0, 0);
    data(
        call(
            s.student(),
            delete(draft).param("expectedVersion", saved.path("version").asString()),
            Map.of()),
        200);
    assertCounts(s, opened, 0, 0);

    UUID event = UUID.randomUUID();
    usage.recordOpened(workspace, attempt, opened, event, NOW);
    usage.recordOpened(workspace, attempt, opened, event, NOW);
    usage.recordOpened(workspace, attempt, opened, UUID.randomUUID(), NOW.plusSeconds(1));
    usage.recordOpened(workspace, attempt, answered, event, NOW);
    usage.recordAnswered(workspace, attempt, Set.of(answered), NOW.plusSeconds(2));
    assertCounts(s, opened, 1, 0);
    assertCounts(s, answered, 0, 1);
    assertCounts(s, new QuestionVersionRef(opened.questionId(), 1), 0, 0);
  }

  @Test
  void deduplicatesConcurrentRetriesAndLateEventsAndRejectsForeignAttemptsAndVersions()
      throws Exception {
    Scenario s = mixedQuestionScenario();
    Scenario foreign = scenario(1, 0, -10, 600);
    UUID workspace = s.teacher().workspaceId();
    JsonNode started = start(s);
    UUID attempt = UUID.fromString(started.path("attemptId").asString());
    UUID foreignAttempt = UUID.fromString(start(foreign).path("attemptId").asString());
    QuestionVersionRef version = new QuestionVersionRef(UUID.fromString(s.question()), 2);
    QuestionVersionRef second = shortAnswer(started, 2);
    QuestionVersionRef wrongVersion = new QuestionVersionRef(second.questionId(), 1);

    rejects(
        () -> usage.recordOpened(workspace, foreignAttempt, version, UUID.randomUUID(), NOW),
        AttemptError.ATTEMPT_NOT_FOUND);
    rejects(
        () -> usage.recordAnswered(foreign.teacher().workspaceId(), attempt, Set.of(version), NOW),
        AttemptError.ATTEMPT_NOT_FOUND);
    rejects(
        () -> usage.recordOpened(workspace, attempt, wrongVersion, UUID.randomUUID(), NOW),
        AttemptError.ATTEMPT_ITEM_NOT_FOUND);
    rejects(
        () -> usage.recordAnswered(workspace, attempt, Set.of(version, wrongVersion), NOW),
        AttemptError.ATTEMPT_ITEM_NOT_FOUND);
    assertCounts(s, version, 0, 0);
    assertCounts(s, second, 0, 0);

    new TransactionTemplate(transactions)
        .executeWithoutResult(
            transaction -> {
              usage.recordAnswered(workspace, attempt, Set.of(version), NOW);
              transaction.setRollbackOnly();
            });
    assertCounts(s, version, 0, 0);

    usage.recordOpened(workspace, attempt, version, UUID.randomUUID(), NOW.plusSeconds(5));
    usage.recordOpened(workspace, attempt, version, UUID.randomUUID(), NOW);
    Set<QuestionVersionRef> finalAnswers = Set.of(version, second);
    CountDownLatch go = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<Void> a = pool.submit(() -> recordAfter(go, workspace, attempt, finalAnswers));
      Future<Void> b = pool.submit(() -> recordAfter(go, workspace, attempt, finalAnswers));
      go.countDown();
      a.get(10, TimeUnit.SECONDS);
      b.get(10, TimeUnit.SECONDS);
    }
    usage.recordAnswered(workspace, attempt, finalAnswers, NOW);
    assertCounts(s, version, 1, 1);
    assertCounts(s, second, 0, 1);
    assertCounts(foreign, new QuestionVersionRef(UUID.fromString(foreign.question()), 2), 0, 0);
    problem(read(foreign.teacher(), route(version)), 404, "QUESTION_NOT_FOUND");
    assertThat(
            jdbc.queryForObject(
                """
                SELECT occurred_at = ? FROM attempt.question_exposures
                WHERE workspace_id = ? AND attempt_id = ? AND question_id = ?
                """,
                Boolean.class,
                java.sql.Timestamp.from(NOW.plusSeconds(5)),
                workspace,
                attempt,
                version.questionId()))
        .isTrue();
  }

  private Void recordAfter(
      CountDownLatch go, UUID workspace, UUID attempt, Set<QuestionVersionRef> versions)
      throws InterruptedException {
    if (!go.await(5, TimeUnit.SECONDS)) throw new AssertionError("Retry did not start");
    usage.recordAnswered(workspace, attempt, versions, NOW.plusSeconds(10));
    return null;
  }

  private JsonNode start(Scenario s) throws Exception {
    at(NOW);
    return data(start(s.student(), s.assignmentId()), 201);
  }

  private QuestionVersionRef shortAnswer(JsonNode started, int version) {
    for (JsonNode item : started.path("items")) {
      if ("SHORT_ANSWER".equals(item.path("type").asString()))
        return new QuestionVersionRef(UUID.fromString(item.path("questionId").asString()), version);
    }
    throw new AssertionError("Missing short-answer fixture");
  }

  private void assertCounts(Scenario s, QuestionVersionRef version, long exposures, long answers)
      throws Exception {
    JsonNode counts = data(read(s.teacher(), route(version)), 200);
    assertThat(counts.path("exposureCount").asLong(-1)).isEqualTo(exposures);
    assertThat(counts.path("answeredCount").asLong(-1)).isEqualTo(answers);
  }

  private String route(QuestionVersionRef version) {
    return "/api/v1/questions/"
        + version.questionId()
        + "/versions/"
        + version.version()
        + "/usage-statistics";
  }

  private void rejects(Runnable call, AttemptError code) {
    assertThatThrownBy(call::run)
        .isInstanceOfSatisfying(
            AttemptException.class, error -> assertThat(error.error()).isEqualTo(code));
  }
}
