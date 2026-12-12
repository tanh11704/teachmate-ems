package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ems.teachmate.attempt.application.port.in.SubmitAttempt;
import com.ems.teachmate.attempt.application.port.in.SubmitAttempt.Receipt;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

class AttemptSubmitApiTests extends AttemptApiFixture {
  @Autowired SubmitAttempt submissions;

  @Test
  void replayAfterDeadlineReturnsOriginalReceiptAndAutosavesCannotChangeSnapshot()
      throws Exception {
    Scenario scenario = scenario(1, 60, -10, 600);
    String id = started(scenario);
    String answerPath = PATH + "/" + id + "/answers/" + scenario.question();
    data(
        call(scenario.student(), put(answerPath), Map.of("selectedKey", "B", "expectedVersion", 0)),
        200);
    UUID key = UUID.randomUUID();
    Map<String, Integer> versions = Map.of(scenario.question(), 1);

    JsonNode original = envelope(submit(scenario.student(), id, key, versions), 200);
    at(NOW.plusSeconds(86400 * 30L));
    JsonNode replay = envelope(submit(scenario.student(), id, key, versions), 200);
    assertThat(replay).isEqualTo(original);
    assertThat(original.path("data").path("status").asString()).isEqualTo("SUBMITTED");
    assertThat(original.path("data").path("submittedAt").asString()).isEqualTo(NOW.toString());
    assertPrivate(original);
    problem(
        submit(scenario.student(), id, key, Map.of(scenario.question(), 2)),
        409,
        "IDEMPOTENCY_KEY_REUSED");
    problem(
        submit(scenario.student(), id, UUID.randomUUID(), versions),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
    problem(
        call(scenario.student(), put(answerPath), Map.of("selectedKey", "A", "expectedVersion", 0)),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");
    problem(
        call(scenario.student(), delete(answerPath).param("expectedVersion", "0"), Map.of()),
        409,
        "ATTEMPT_NOT_IN_PROGRESS");

    JsonNode read = data(call(scenario.student(), get(PATH + "/" + id), Map.of()), 200);
    assertThat(read.path("status").asString()).isEqualTo("SUBMITTED");
    assertThat(read.path("submittedAt")).isEqualTo(original.path("data").path("submittedAt"));
    assertThat(read.path("items").get(0).path("answer").path("selectedKey").asString())
        .isEqualTo("B");
    assertThat(read.path("items").get(0).path("answerVersion").asInt()).isEqualTo(1);
    assertThat(receiptCount(id)).isEqualTo(1);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE attempt.submission_receipts SET submitted_at = CURRENT_TIMESTAMP WHERE attempt_id=?",
                    UUID.fromString(id)))
        .isInstanceOf(DataAccessException.class);
    assertThat(outbox(id).path("payload").path("idempotencyKey").asString())
        .isEqualTo(key.toString());
  }

  @ParameterizedTest
  @ValueSource(ints = {-200, 0, 1})
  void assignmentDeadlineUsesTrustedReceiptTimeWithInclusiveUpperBound(int offsetMillis)
      throws Exception {
    Scenario scenario = scenario(1, 0, -10, 1800);
    String id = started(scenario);
    Instant receivedAt = NOW.plusSeconds(1800).plusMillis(offsetMillis);
    at(receivedAt);
    ResultActions request =
        call(
            scenario.student(),
            post(PATH + "/" + id + "/submit")
                .header("Idempotency-Key", UUID.randomUUID())
                .header("X-Received-At", NOW.minusSeconds(60)),
            Map.of("answerVersions", Map.of()));
    if (offsetMillis > 0) {
      problem(request, 409, "ATTEMPT_DEADLINE_PASSED");
      assertThat(receiptCount(id)).isZero();
    } else {
      assertThat(data(request, 200).path("submittedAt").asString())
          .isEqualTo(receivedAt.toString());
      assertThat(receiptCount(id)).isEqualTo(1);
    }
  }

  @Test
  void durationDeadlineAndStartTimeUseTheExistingPolicyRules() throws Exception {
    Scenario scenario = scenario(1, 60, -10, 600);
    String id = started(scenario);
    UUID key = UUID.randomUUID();
    at(NOW.minusMillis(1));
    problem(submit(scenario.student(), id, key, Map.of()), 409, "ATTEMPT_DEADLINE_PASSED");
    at(NOW.plusSeconds(60).plusNanos(1));
    problem(submit(scenario.student(), id, key, Map.of()), 409, "ATTEMPT_DEADLINE_PASSED");
    assertThat(receiptCount(id)).isZero();
  }

  @Test
  void onTimeSubmissionCanFinishAfterStartRetiresItsAttempt() throws Exception {
    Scenario scenario = scenario(2, 60, -10, 600);
    String id = started(scenario);
    Instant receivedAt = NOW.plusSeconds(60).minusMillis(200);
    at(NOW.plusSeconds(60));
    data(start(scenario.student(), scenario.assignmentId()), 201);
    assertThat(
            data(call(scenario.student(), get(PATH + "/" + id), Map.of()), 200)
                .path("status")
                .asString())
        .isEqualTo("EXPIRED");

    // Simulate a complete HTTP request whose business processing was delayed until now.
    TenantContext student =
        new TenantContext(
            scenario.student().workspaceId(), scenario.student().id(), "tm66-delayed-submission");
    Receipt receipt =
        submissions.submit(student, UUID.fromString(id), UUID.randomUUID(), Map.of(), receivedAt);
    assertThat(receipt.submittedAt()).isEqualTo(receivedAt);
    assertThat(
            data(call(scenario.student(), get(PATH + "/" + id), Map.of()), 200)
                .path("status")
                .asString())
        .isEqualTo("SUBMITTED");
    assertThat(countAttempts(scenario.assignmentId())).isEqualTo(2);
    assertThat(receiptCount(id)).isEqualTo(1);
  }

  @Test
  void simultaneousSubmissionsCommitOneReceiptAndOneEventWithoutAnalytics() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String id = started(scenario);
    UUID key = UUID.randomUUID();
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch go = new CountDownLatch(1);
    Callable<JsonNode> task =
        () -> {
          ready.countDown();
          assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
          return envelope(submit(scenario.student(), id, key, Map.of()), 200);
        };
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<JsonNode> first = executor.submit(task);
      Future<JsonNode> second = executor.submit(task);
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      go.countDown();
      assertThat(first.get(20, TimeUnit.SECONDS)).isEqualTo(second.get(20, TimeUnit.SECONDS));
    }
    assertThat(receiptCount(id)).isEqualTo(1);
    JsonNode event = outbox(id);
    assertThat(event.path("tenantId").asString())
        .isEqualTo(scenario.teacher().workspaceId().toString());
    assertThat(event.path("receivedAt").asString()).isEqualTo(NOW.toString());
    assertThat(event.path("payload").path("submittedAt").asString()).isEqualTo(NOW.toString());
    assertThat(event.path("payload").size()).isEqualTo(3);
  }

  @Test
  void validatesVersionsAndRechecksOwnershipAndMembershipBeforeReplay() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String id = started(scenario);
    UUID key = UUID.randomUUID();
    problem(submit(scenario.teacher(), id, key, Map.of()), 403, "ASSESSMENT_ACCESS_DENIED");
    problem(submit(member("STUDENT"), id, key, Map.of()), 404, "ATTEMPT_NOT_FOUND");
    problem(
        call(
            scenario.student(),
            post(PATH + "/" + id + "/submit"),
            Map.of("answerVersions", Map.of())),
        400,
        "SUBMISSION_KEY_INVALID");
    problem(
        call(
            scenario.student(),
            post(PATH + "/" + id + "/submit").header("Idempotency-Key", key),
            Map.of("answerVersions", Map.of(scenario.question(), "1"))),
        422,
        "SUBMISSION_INVALID");
    problem(
        submit(scenario.student(), id, key, Map.of(scenario.question(), 1)),
        409,
        "SUBMISSION_ANSWERS_CHANGED");
    assertThat(receiptCount(id)).isZero();
    data(submit(scenario.student(), id, key, Map.of()), 200);
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        scenario.student().id(),
        scenario.student().workspaceId());
    submit(scenario.student(), id, key, Map.of()).andExpect(status().isForbidden());
    assertThat(receiptCount(id)).isEqualTo(1);
  }

  private String started(Scenario scenario) throws Exception {
    at(NOW);
    return data(start(scenario.student(), scenario.assignmentId()), 201)
        .path("attemptId")
        .asString();
  }

  private ResultActions submit(Actor student, String id, UUID key, Map<String, Integer> versions)
      throws Exception {
    return call(
        student,
        post(PATH + "/" + id + "/submit").header("Idempotency-Key", key),
        Map.of("answerVersions", versions));
  }

  private JsonNode envelope(ResultActions actions, int status) throws Exception {
    MockHttpServletResponse response =
        actions.andExpect(header().exists("X-Correlation-Id")).andReturn().getResponse();
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
    return json.readTree(response.getContentAsByteArray());
  }

  private int receiptCount(String id) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM attempt.submission_receipts WHERE attempt_id=?",
        Integer.class,
        UUID.fromString(id));
  }

  private JsonNode outbox(String id) {
    return json.readTree(
        jdbc.queryForObject(
            """
        SELECT payload::text FROM platform.domain_event_outbox
        WHERE aggregate_id=? AND event_type='attempt.submitted'
        """,
            String.class,
            UUID.fromString(id)));
  }
}
