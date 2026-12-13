package com.ems.teachmate.attempt;

import static com.ems.teachmate.questionbank.infrastructure.messaging.kafka.QuestionStatisticsConsumerFixture.deliver;
import static com.ems.teachmate.support.ConsentTestPolicy.FLAG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.questionbank.application.port.in.QuestionStatisticsUseCase;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class AttemptConsentApiTests extends ConsentAttemptFixture {
  @Autowired QuestionStatisticsUseCase statistics;
  @Autowired DomainEventPublisher outbox;
  @Autowired PlatformTransactionManager transactions;

  @Test
  void enforcementWithPolicyGatesStartAnswersAndAnalyticsWhilePreservingSavedWork()
      throws Exception {
    Scenario ongoing = scenario(1, 0, -10, 600);
    Scenario blocked = scenario(1, 0, -10, 600);
    at(NOW);
    Actor admin = member("SYSTEM_ADMIN");
    String policy = policy(admin);

    // Published policy alone is dark. Start and autosave are the legacy path without a flag.
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM feature_flag.flags WHERE key=?", Integer.class, FLAG))
        .isZero();
    JsonNode started = data(start(ongoing.student(), ongoing.assignmentId()), 201);
    UUID attemptId = UUID.fromString(started.path("attemptId").asString());
    String attempt = PATH + "/" + attemptId;
    String answer = attempt + "/answers/" + ongoing.question();
    data(
        call(ongoing.student(), put(answer), Map.of("selectedKey", "B", "expectedVersion", 0)),
        200);
    int revision = flag(admin, 0, "OFF");
    revision = flag(admin, revision, "ON");
    int before = startEvents(blocked);
    problem(start(blocked.student(), blocked.assignmentId()), 403, "GUARDIAN_CONSENT_REQUIRED")
        .andExpect(
            jsonPath("$.detail")
                .value(
                    "Bài làm đã lưu được giữ nguyên. Cần người giám hộ xác nhận để tiếp tục; liên hệ giáo viên nếu cần hỗ trợ."));
    assertThat(countAttempts(blocked.assignmentId())).isZero();
    assertThat(startEvents(blocked)).isEqualTo(before);
    problem(
        call(ongoing.student(), put(answer), Map.of("selectedKey", "C", "expectedVersion", 1)),
        403,
        "GUARDIAN_CONSENT_REQUIRED");

    declare(ongoing.student(), policy);
    declare(blocked.student(), policy);
    Actor parent = linkedParent(ongoing.student());
    Actor otherParent = linkedParent(blocked.student());
    String core =
        give(parent, ongoing.student(), policy, "CORE_ASSESSMENT").get(0).path("id").asString();
    give(otherParent, blocked.student(), policy, "CORE_ASSESSMENT");
    data(start(blocked.student(), blocked.assignmentId()), 201);
    data(
        call(ongoing.student(), put(answer), Map.of("selectedKey", "C", "expectedVersion", 1)),
        200);

    UUID question = UUID.fromString(ongoing.question());
    UUID sourceWorkspace =
        jdbc.queryForObject(
            "SELECT workspace_id FROM attempt.attempts WHERE id=?", UUID.class, attemptId);
    assertThat(sourceWorkspace).isEqualTo(ongoing.teacher().workspaceId());
    String event = outboxPayload(attemptId, question, sourceWorkspace, 1, true);
    assertThat(json.readTree(event).path("tenantId").asString())
        .isEqualTo(sourceWorkspace.toString());
    deliver(event, json, statistics);
    assertThat(contributions(attemptId)).isZero();
    String analytics =
        give(parent, ongoing.student(), policy, "LEARNING_ANALYTICS").get(0).path("id").asString();
    deliver(
        outboxPayload(attemptId, question, blocked.teacher().workspaceId(), 1, true),
        json,
        statistics);
    ObjectNode missingTenant = (ObjectNode) json.readTree(event);
    missingTenant.remove("tenantId");
    deliver(json.writeValueAsString(missingTenant), json, statistics);
    assertThat(contributions(attemptId)).isZero();
    deliver(event, json, statistics);
    deliver(event, json, statistics);
    assertThat(contributions(attemptId)).isEqualTo(1);
    assertThat(sampleSize(question)).isEqualTo(1);
    withdraw(parent, analytics);
    deliver(event, json, statistics);
    deliver(outboxPayload(attemptId, question, sourceWorkspace, 2, false), json, statistics);
    assertThat(sampleSize(question)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT last_event_version FROM questionbank.question_statistic_contributions WHERE attempt_id=?
        """,
                Long.class,
                attemptId))
        .isEqualTo(1L);

    JsonNode beforeWithdraw = data(read(ongoing.student(), attempt), 200);
    withdraw(parent, core);
    problem(
        call(ongoing.student(), put(answer), Map.of("selectedKey", "B", "expectedVersion", 2)),
        403,
        "GUARDIAN_CONSENT_REQUIRED");
    problem(
        call(ongoing.student(), delete(answer).param("expectedVersion", "2"), Map.of()),
        403,
        "GUARDIAN_CONSENT_REQUIRED");
    problem(
        call(ongoing.student(), put(attempt + "/reviews/current"), Map.of("enabled", true)),
        403,
        "GUARDIAN_CONSENT_REQUIRED");
    problem(
        call(
            ongoing.student(),
            put(attempt + "/question-flags/" + question),
            Map.of("enabled", true)),
        403,
        "GUARDIAN_CONSENT_REQUIRED");
    problem(
        call(
            ongoing.student(),
            post(attempt + "/submit").header("Idempotency-Key", UUID.randomUUID()),
            Map.of("answerVersions", Map.of(ongoing.question(), 2))),
        403,
        "GUARDIAN_CONSENT_REQUIRED");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM attempt.attempt_scores WHERE attempt_id=?",
                Integer.class,
                attemptId))
        .isZero();
    assertThat(data(read(ongoing.student(), attempt), 200)).isEqualTo(beforeWithdraw);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM attempt.attempt_answers WHERE attempt_id=?",
                Integer.class,
                attemptId))
        .isEqualTo(1);
    give(parent, ongoing.student(), policy, "CORE_ASSESSMENT");
    assertThat(
            data(
                    call(
                        ongoing.student(),
                        put(answer),
                        Map.of("selectedKey", "B", "expectedVersion", 2)),
                    200)
                .path("version")
                .asInt())
        .isEqualTo(3);
    jdbc.update(
        "UPDATE questionbank.question_statistics SET sample_size=2 WHERE question_id=?", question);
    statistics.reconcileAll();
    assertThat(sampleSize(question)).isEqualTo(2);
    flag(admin, revision, "OFF");
    statistics.reconcileAll();
    assertThat(sampleSize(question)).isEqualTo(1);
  }

  private int startEvents(Scenario scenario) {
    return jdbc.queryForObject(
        """
        SELECT count(*) FROM platform.domain_event_outbox
        WHERE event_type='attempt.started' AND tenant_id=?
        """,
        Integer.class,
        scenario.teacher().workspaceId());
  }

  private int contributions(UUID attemptId) {
    return jdbc.queryForObject(
        """
        SELECT count(*) FROM questionbank.question_statistic_contributions WHERE attempt_id=?
        """,
        Integer.class,
        attemptId);
  }

  private long sampleSize(UUID questionId) {
    return jdbc.queryForObject(
        "SELECT sample_size FROM questionbank.question_statistics WHERE question_id=?",
        Long.class,
        questionId);
  }

  private String outboxPayload(
      UUID attemptId, UUID question, UUID workspace, long version, boolean correct) {
    UUID eventId = UUID.randomUUID();
    // A scoring producer is pending. Publish the contract's fixture with the real outbox
    // serializer.
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status ->
                outbox.publish(
                    new DomainEventEnvelope(
                        eventId,
                        "attempt.question-result-finalized",
                        1,
                        workspace,
                        attemptId,
                        NOW,
                        null,
                        "tm185-consumer-test",
                        null,
                        "core-service",
                        Map.of(
                            "attemptId",
                            attemptId,
                            "questionId",
                            question,
                            "eventVersion",
                            version,
                            "eligible",
                            true,
                            "isCorrect",
                            correct,
                            "score",
                            correct ? BigDecimal.ONE : BigDecimal.ZERO,
                            "maxScore",
                            BigDecimal.ONE,
                            "finalizedAt",
                            NOW.toString()))));
    return jdbc.queryForObject(
        "SELECT payload FROM platform.domain_event_outbox WHERE event_id=?", String.class, eventId);
  }
}
