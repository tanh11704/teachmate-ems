package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.HashMap;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

// Isolate the published consent policy and feature flag from the other consent API tests.
@TestPropertySource(properties = "teachmate.feature-flags.environment=TEST")
class TelemetryIngestApiTests extends ConsentAttemptFixture {
  private static final String BATCH = "/api/v1/telemetry/batch";

  @Test
  void acceptsAndReplaysAMixedBatchWithTenantScopedOutboxAndExposure() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    Actor actor = scenario.student();
    UUID attemptWorkspace = scenario.teacher().workspaceId();
    assertThat(actor.workspaceId()).isNotEqualTo(attemptWorkspace);
    UUID openId = UUID.randomUUID();
    UUID selectId = UUID.randomUUID();
    Map<String, Object> answer =
        new HashMap<>(
            Map.of("attemptId", attempt, "questionId", scenario.question(), "elapsed", 0));
    answer.put("value", null);
    List<Map<String, Object>> events =
        List.of(
            opened(openId, attempt, scenario.question()),
            event(selectId, attempt, scenario.question(), "answer.selected", answer),
            opened(UUID.randomUUID(), attempt, UUID.randomUUID().toString()));

    JsonNode first = envelope(send(actor, events), 202);
    assertThat(first.path("meta").path("correlationId").asString()).isNotBlank();
    assertCounts(first.path("data"), 2, 0, 1);
    assertThat(first.at("/data/rejections/0/code").asString()).isEqualTo("QUESTION_NOT_IN_ATTEMPT");
    assertThat(first.at("/data/rejections/0/index").asInt()).isEqualTo(2);
    assertCounts(data(send(actor, events), 202), 2, 2, 1);
    assertThat(receipts(attempt)).isEqualTo(2);
    assertThat(exposures(attempt)).isEqualTo(1);
    assertThat(
            eventPayload(openId, attemptWorkspace, attempt, "question.opened")
                .path("receivedAt")
                .asString())
        .isEqualTo(NOW.toString());
    assertThat(
            eventPayload(selectId, attemptWorkspace, attempt, "answer.selected")
                .path("payload")
                .path("value")
                .isNull())
        .isTrue();
    assertThat(receiptWorkspace(openId)).isEqualTo(attemptWorkspace);
    assertThat(receiptWorkspace(selectId)).isEqualTo(attemptWorkspace);
  }

  @Test
  void keepsEachAttemptsWorkspaceWhenOneBatchSpansTwoClassrooms() throws Exception {
    Scenario first = scenario(1, 0, -10, 600);
    Actor student = first.student();
    Scenario second = scenarioWithPeer(student);
    String firstAttempt = started(first);
    String secondAttempt =
        data(start(student, second.assignmentId()), 201).path("attemptId").asString();
    UUID firstEvent = UUID.randomUUID();
    UUID secondEvent = UUID.randomUUID();
    List<Map<String, Object>> events =
        List.of(
            opened(firstEvent, firstAttempt, first.question()),
            opened(secondEvent, secondAttempt, second.question()));

    assertCounts(data(send(student, events), 202), 2, 0, 0);
    assertCounts(data(send(student, events), 202), 2, 2, 0);
    assertThat(receiptWorkspace(firstEvent)).isEqualTo(first.teacher().workspaceId());
    assertThat(receiptWorkspace(secondEvent)).isEqualTo(second.teacher().workspaceId());
    eventPayload(firstEvent, first.teacher().workspaceId(), firstAttempt, "question.opened");
    eventPayload(secondEvent, second.teacher().workspaceId(), secondAttempt, "question.opened");
  }

  @Test
  void concurrentlyClaimedEventProducesOneReceiptAndOneExposure() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    Actor actor = scenario.student();
    UUID eventId = UUID.randomUUID();
    List<Map<String, Object>> events = List.of(opened(eventId, attempt, scenario.question()));
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      Future<JsonNode> first =
          executor.submit(
              () -> {
                start.await();
                return data(send(actor, events), 202);
              });
      Future<JsonNode> second =
          executor.submit(
              () -> {
                start.await();
                return data(send(actor, events), 202);
              });
      start.countDown();
      JsonNode a = first.get(20, TimeUnit.SECONDS);
      JsonNode b = second.get(20, TimeUnit.SECONDS);
      assertCounts(a, 1, a.path("duplicates").asInt(), 0);
      assertCounts(b, 1, b.path("duplicates").asInt(), 0);
      assertThat(a.path("duplicates").asInt() + b.path("duplicates").asInt()).isEqualTo(1);
    }
    assertThat(receipts(attempt)).isEqualTo(1);
    assertThat(exposures(attempt)).isEqualTo(1);
    eventPayload(eventId, scenario.teacher().workspaceId(), attempt, "question.opened");
  }

  @Test
  void enforcesRoleActiveMembershipAttemptOwnershipAndWorkspace() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    Actor actor = scenario.student();
    Actor other = member("STUDENT");
    UUID attemptWorkspace = scenario.teacher().workspaceId();
    List<Map<String, Object>> events =
        List.of(opened(UUID.randomUUID(), attempt, scenario.question()));
    problem(send(scenario.teacher(), events), 403, "ASSESSMENT_ACCESS_DENIED");
    send(other, events)
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.data.rejections[0].code").value("ATTEMPT_NOT_FOUND"));

    problem(raw(actor, "{\"events\":[]}", false), 400, "TENANT_CONTEXT_REQUIRED");
    problem(
        mvc.perform(
            post(BATCH)
                .with(jwtFor(actor))
                .header("X-Tenant-Id", attemptWorkspace)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("events", events)))),
        403,
        "CROSS_TENANT_ACCESS_DENIED");

    problem(
        mvc.perform(
            post(BATCH)
                .with(
                    jwt()
                        .jwt(
                            token ->
                                token
                                    .subject(actor.id().toString())
                                    .claim(
                                        "memberships",
                                        List.of(
                                            actor.workspaceId().toString(),
                                            attemptWorkspace.toString()))))
                .header("X-Tenant-Id", attemptWorkspace)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("events", events)))),
        403,
        "ASSESSMENT_ACCESS_DENIED");

    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=? AND workspace_id=?",
        actor.id(),
        actor.workspaceId());
    problem(send(actor, events), 403, "ASSESSMENT_ACCESS_DENIED");
    assertThat(receipts(attempt)).isZero();
  }

  @Test
  void validatesBatchShapeSizeAndKeepsItemFailuresInTheReceipt() throws Exception {
    Actor actor = member("STUDENT");
    problem(raw(actor, "{", true), 400, "INVALID_REQUEST");
    problem(raw(actor, "{\"events\":[],\"tenantId\":\"ignored\"}", true), 400, "INVALID_REQUEST");
    for (String body : List.of("{}", "{\"events\":null}", "{\"events\":{}}", "{\"events\":[]}")) {
      problem(raw(actor, body, true), 422, "TELEMETRY_BATCH_INVALID")
          .andExpect(jsonPath("$.errors[0].field").value("/events"));
    }
    problem(send(actor, Collections.nCopies(101, Map.of())), 422, "TELEMETRY_BATCH_INVALID");
    send(actor, Collections.nCopies(100, Map.of()))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.data.rejected").value(100));
    raw(actor, "{\"events\":[false]}", true)
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.data.rejections[0].eventId").isEmpty())
        .andExpect(jsonPath("$.data.rejections[0].code").value("INVALID_EVENT"));
    String body = "{\"events\":[false]}";
    String exact = body + " ".repeat(262144 - body.length());
    raw(actor, exact, true).andExpect(status().isAccepted());
    problem(raw(actor, exact + " ", true), 413, "TELEMETRY_BATCH_TOO_LARGE");
  }

  @Test
  void deniedAnalyticsCreatesNoReceiptOutboxOrExposure() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    Actor actor = scenario.student();
    Actor admin = member("SYSTEM_ADMIN");
    String policy = policy(admin);
    int revision = flag(admin, 0, "OFF");
    revision = flag(admin, revision, "ON");
    try {
      declare(scenario.student(), policy);
      Actor parent = linkedParent(scenario.student());
      give(parent, scenario.student(), policy, "CORE_ASSESSMENT");
      UUID eventId = UUID.randomUUID();
      List<Map<String, Object>> events = List.of(opened(eventId, attempt, scenario.question()));
      send(actor, events)
          .andExpect(status().isAccepted())
          .andExpect(jsonPath("$.data.rejections[0].code").value("ANALYTICS_NOT_PERMITTED"));
      assertThat(receipts(attempt)).isZero();
      assertThat(exposures(attempt)).isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM platform.domain_event_outbox WHERE event_id=?",
                  Integer.class,
                  eventId))
          .isZero();

      give(parent, scenario.student(), policy, "LEARNING_ANALYTICS");
      assertCounts(data(send(actor, events), 202), 1, 0, 0);
      assertThat(receipts(attempt)).isEqualTo(1);
      assertThat(exposures(attempt)).isEqualTo(1);
    } finally {
      flag(admin, revision, "OFF");
    }
  }

  @Test
  void theSixtyFirstTelemetryRequestDoesNotBlockSavingOrSubmitting() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    Actor actor = scenario.student();
    List<Map<String, Object>> events =
        List.of(opened(UUID.randomUUID(), attempt, scenario.question()));
    for (int attemptNumber = 0; attemptNumber < 60; attemptNumber++) {
      send(actor, events).andExpect(status().isAccepted());
    }
    problem(send(actor, events), 429, "RATE_LIMIT_EXCEEDED")
        .andExpect(header().exists("Retry-After"));
    data(
        call(
            actor,
            put(PATH + "/" + attempt + "/answers/" + scenario.question()),
            Map.of("selectedKey", "A", "expectedVersion", 0)),
        200);
    data(submit(actor, attempt, UUID.randomUUID(), Map.of(scenario.question(), 1)), 200);
  }

  @Test
  void eventIdCollisionDoesNotOverwriteANonTelemetryOutboxRow() throws Exception {
    Scenario scenario = scenario(1, 0, -10, 600);
    String attempt = started(scenario);
    Actor actor = scenario.student();
    UUID eventId =
        jdbc.queryForObject(
            "SELECT event_id FROM platform.domain_event_outbox WHERE aggregate_id=? AND event_type='attempt.started'",
            UUID.class,
            UUID.fromString(attempt));
    send(actor, List.of(opened(eventId, attempt, scenario.question())))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.data.rejections[0].code").value("EVENT_ID_CONFLICT"));
    assertThat(receipts(attempt)).isZero();
    assertThat(exposures(attempt)).isZero();
    assertThat(
            eventPayload(eventId, scenario.teacher().workspaceId(), attempt, "attempt.started")
                .path("eventType")
                .asString())
        .isEqualTo("attempt.started");
  }

  private ResultActions send(Actor actor, List<Map<String, Object>> events) throws Exception {
    return call(actor, post(BATCH), Map.of("events", events));
  }

  private ResultActions raw(Actor actor, String body, boolean tenant) throws Exception {
    MockHttpServletRequestBuilder request =
        post(BATCH).with(jwtFor(actor)).contentType(MediaType.APPLICATION_JSON).content(body);
    if (tenant) request.header("X-Tenant-Id", actor.workspaceId());
    return mvc.perform(request);
  }

  private Map<String, Object> opened(UUID id, String attempt, String question) {
    return event(
        id,
        attempt,
        question,
        "question.opened",
        Map.of(
            "attemptId", attempt, "questionId", question, "index", 1, "timestamp", NOW.toString()));
  }

  private Map<String, Object> event(
      UUID id, String attempt, String question, String type, Map<String, Object> payload) {
    return Map.of(
        "eventId",
        id,
        "eventType",
        type,
        "schemaVersion",
        1,
        "attemptId",
        attempt,
        "questionId",
        question,
        "occurredAt",
        NOW.toString(),
        "payload",
        payload);
  }

  private int receipts(String attempt) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM telemetry.event_receipts WHERE attempt_id=?",
        Integer.class,
        UUID.fromString(attempt));
  }

  private UUID receiptWorkspace(UUID eventId) {
    return jdbc.queryForObject(
        "SELECT workspace_id FROM telemetry.event_receipts WHERE event_id=?", UUID.class, eventId);
  }

  private int exposures(String attempt) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM attempt.question_exposures WHERE attempt_id=?",
        Integer.class,
        UUID.fromString(attempt));
  }

  private JsonNode eventPayload(UUID eventId, UUID workspace, String attempt, String type) {
    return json.readTree(
        jdbc.queryForObject(
            """
        SELECT payload FROM platform.domain_event_outbox
        WHERE event_id=? AND tenant_id=? AND aggregate_id=? AND event_type=?
        """,
            String.class,
            eventId,
            workspace,
            UUID.fromString(attempt),
            type));
  }

  private void assertCounts(JsonNode data, int accepted, int duplicates, int rejected) {
    assertThat(data.path("accepted").asInt()).isEqualTo(accepted);
    assertThat(data.path("duplicates").asInt()).isEqualTo(duplicates);
    assertThat(data.path("rejected").asInt()).isEqualTo(rejected);
  }
}
