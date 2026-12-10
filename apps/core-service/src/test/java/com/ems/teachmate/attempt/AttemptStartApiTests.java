package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class AttemptStartApiTests extends AttemptApiFixture {
  @Test
  void onlyAnActiveStudentWithTakePermissionCanStartOrRead() throws Exception {
    Actor student = member("STUDENT");
    Actor teacher = member("TEACHER");
    Actor reviewer = member("REVIEWER");
    UUID unknown = UUID.randomUUID();
    String path = PATH + "/" + unknown;
    String request = json.writeValueAsString(Map.of("assignmentId", unknown));
    problem(
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(request)),
        401,
        "UNAUTHENTICATED");
    problem(mvc.perform(get(path)), 401, "UNAUTHENTICATED");
    problem(
        mvc.perform(
            post(PATH)
                .with(jwtFor(student))
                .contentType(MediaType.APPLICATION_JSON)
                .content(request)),
        400,
        "TENANT_CONTEXT_REQUIRED");
    problem(mvc.perform(get(path).with(jwtFor(student))), 400, "TENANT_CONTEXT_REQUIRED");
    problem(
        mvc.perform(get(path).with(jwtFor(student)).header("X-Tenant-Id", teacher.workspaceId())),
        403,
        "ASSESSMENT_ACCESS_DENIED");
    assertDenied(teacher, unknown);
    assertDenied(reviewer, unknown);
    problem(call(student, post(PATH), Map.of()), 422, "VALIDATION_ERROR")
        .andExpect(jsonPath("$.errors[0].field").value("/assignmentId"));
    problem(
        call(student, post(PATH), Map.of("assignmentId", "not-a-uuid")), 400, "INVALID_REQUEST");
    problem(read(student, PATH + "/not-a-uuid"), 400, "INVALID_REQUEST");

    jdbc.update(
        """
        INSERT INTO identity.account_permission_overrides(account_id, workspace_id, permission_code, effect)
        VALUES (?, ?, 'ASSESSMENT_TAKE', 'DENY')
        """,
        student.id(),
        student.workspaceId());
    assertDenied(student, unknown);
    jdbc.update(
        "DELETE FROM identity.account_permission_overrides WHERE account_id=?", student.id());
    jdbc.update(
        "UPDATE identity.memberships SET status='SUSPENDED' WHERE account_id=?", student.id());
    assertDenied(student, unknown);
    jdbc.update("UPDATE identity.memberships SET status='ACTIVE' WHERE account_id=?", student.id());
    jdbc.update("UPDATE identity.accounts SET status='DISABLED' WHERE id=?", student.id());
    assertDenied(student, unknown);
  }

  @Test
  void pinsPublicationInTeacherWorkspaceAndIgnoresClientPolicyFields() throws Exception {
    Scenario s = scenario(3, 7200, 0, 1800);
    at(NOW.plusNanos(123_456_789));
    JsonNode started =
        data(
            call(
                s.student(),
                post(PATH),
                Map.of(
                    "assignmentId",
                    s.assignmentId(),
                    "policyVersion",
                    999,
                    "startedAt",
                    "invalid",
                    "deadline",
                    "invalid",
                    "maxAttempts",
                    80)),
            201);
    UUID attemptId = UUID.fromString(started.path("attemptId").asString());
    assertThat(started.path("attemptNumber").asInt()).isEqualTo(1);
    assertThat(started.path("maxAttempts").asInt()).isEqualTo(3);
    assertThat(started.path("startedAt").asString()).isEqualTo("2026-12-04T09:30:00.123456Z");
    assertThat(started.path("deadline").asString()).isEqualTo(NOW.plusSeconds(1800).toString());
    assertThat(started.path("items").get(0).path("questionId").asString()).isEqualTo(s.question());
    assertThat(started.path("items").get(0).path("options").size()).isEqualTo(4);
    assertPrivate(started);

    JsonNode resumed = data(start(s.student(), s.assignmentId()), 200);
    assertThat(resumed).isEqualTo(started);
    assertPrivate(resumed);
    assertThat(countAttempts(s.assignmentId())).isEqualTo(1);
    Map<String, Object> persisted =
        jdbc.queryForMap(
            """
        SELECT workspace_id, assessment_id, publication_id, policy_version, items_version,
            window_opens_at, window_closes_at
        FROM attempt.attempts WHERE id=?
        """,
            attemptId);
    assertThat(persisted)
        .containsEntry("workspace_id", s.teacher().workspaceId())
        .containsEntry("assessment_id", s.assessmentId())
        .containsEntry("publication_id", s.publicationId())
        .containsEntry("policy_version", 1)
        .containsEntry("items_version", 1);
    assertThat(((java.sql.Timestamp) persisted.get("window_opens_at")).toInstant()).isEqualTo(NOW);
    assertThat(((java.sql.Timestamp) persisted.get("window_closes_at")).toInstant())
        .isEqualTo(NOW.plusSeconds(1800));
    assertThat(
            jdbc.queryForObject(
                "SELECT points FROM attempt.attempt_items WHERE attempt_id=?",
                BigDecimal.class,
                attemptId))
        .isEqualByComparingTo("2.00");
    Map<String, Object> event =
        jdbc.queryForMap(
            """
        SELECT tenant_id, payload::text FROM platform.domain_event_outbox
        WHERE event_type='attempt.started' AND aggregate_id=?
        """,
            attemptId);
    assertThat(event.get("tenant_id")).isEqualTo(s.teacher().workspaceId());
    JsonNode envelope = json.readTree((String) event.get("payload"));
    assertThat(envelope.path("eventType").asString()).isEqualTo("attempt.started");
    assertThat(envelope.path("schemaVersion").asInt()).isEqualTo(1);
    JsonNode payload = envelope.path("payload");
    assertThat(payload.path("attemptId").asString()).isEqualTo(attemptId.toString());
    assertThat(payload.path("studentId").asString()).isEqualTo(s.student().id().toString());
    assertThat(payload.path("assessmentId").asString()).isEqualTo(s.assessmentId().toString());
    assertThat(payload.path("startedAt")).isEqualTo(started.path("startedAt"));
    assertThat(payload.path("deadline")).isEqualTo(started.path("deadline"));

    String newQuestion = question(s.teacher(), s.concept(), "Đề mới");
    revise(s, 1, "Tiêu đề bản mới", 5, 600, "SCORE_AND_CORRECTNESS", 200);
    items(s, 1, newQuestion);
    publish(s, UUID.randomUUID(), 2, 2, 201);
    JsonNode readBack = data(read(s.student(), PATH + "/" + attemptId), 200);
    assertThat(readBack).isEqualTo(started);
    assertPrivate(readBack);
    assertThat(data(read(s.student(), PATH + "/" + attemptId), 200)).isEqualTo(readBack);
    assertThat(
            jdbc.queryForObject(
                "SELECT policy_version FROM attempt.attempts WHERE id=?", Integer.class, attemptId))
        .isEqualTo(1);

    revise(s, 2, "Tiêu đề bản mới", 5, 600, "FULL_EXPLANATION", 200);
    problem(publication(s, UUID.randomUUID(), 3, 2), 409, "ASSESSMENT_FEEDBACK_FROZEN");
  }

  @Test
  void concealsOtherStudentsAttemptsAndRejectsStudentsWhoAreNoLongerEligible() throws Exception {
    Scenario s = scenario(3, 0, -100, 1800);
    Actor other = member("STUDENT");
    Actor reviewer = member("REVIEWER");
    at(NOW);
    problem(start(other, s.assignmentId()), 404, "ASSIGNMENT_NOT_FOUND");
    String attempt = data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString();
    problem(read(other, PATH + "/" + attempt), 404, "ATTEMPT_NOT_FOUND");
    problem(read(s.teacher(), PATH + "/" + attempt), 403, "ASSESSMENT_ACCESS_DENIED");
    problem(start(reviewer, s.assignmentId()), 403, "ASSESSMENT_ACCESS_DENIED");
    data(
        call(
            s.student(),
            post("/api/v1/classrooms/my-enrollments/" + s.enrollment() + "/withdraw"),
            Map.of()),
        200);
    problem(start(s.student(), s.assignmentId()), 404, "ASSIGNMENT_NOT_FOUND");
    problem(read(s.student(), PATH + "/" + attempt), 404, "ATTEMPT_NOT_FOUND");
    assertThat(countAttempts(s.assignmentId())).isEqualTo(1);
  }

  @Test
  void rejectsBeforeOpeningAtClosingAndWhenClassIsArchived() throws Exception {
    Scenario s = scenario(1, 0, 60, 600);
    at(NOW);
    problem(start(s.student(), s.assignmentId()), 409, "ATTEMPT_WINDOW_CLOSED");
    at(NOW.plusSeconds(600));
    problem(start(s.student(), s.assignmentId()), 409, "ATTEMPT_WINDOW_CLOSED");
    at(NOW.plusSeconds(60));
    data(
        call(s.teacher(), post("/api/v1/classrooms/" + s.classroomId() + "/archive"), Map.of()),
        200);
    problem(start(s.student(), s.assignmentId()), 404, "ASSIGNMENT_NOT_FOUND");
    assertThat(countAttempts(s.assignmentId())).isZero();
  }

  @Test
  void lastLiveAttemptRemainsResumableFromTheCatalogUntilItsDeadline() throws Exception {
    Scenario s = scenario(1, 60, -10, 1800);
    at(NOW);
    JsonNode started = data(start(s.student(), s.assignmentId()), 201);
    Instant deadline = Instant.parse(started.path("deadline").asString());
    at(deadline.minusNanos(1));

    String catalog = "/api/v1/student-assignments";
    JsonNode card = data(read(s.student(), catalog + "?status=OPEN"), 200).path("items").get(0);
    assertThat(card.path("assignmentId").asString()).isEqualTo(s.assignmentId().toString());
    assertThat(card.path("status").asString()).isEqualTo("OPEN");
    assertThat(card.path("attemptsUsed").asInt()).isEqualTo(1);
    assertThat(card.path("attemptsRemaining").asInt()).isZero();
    assertThat(card.path("startable").asBoolean()).isTrue();
    assertThat(card.path("resumable").asBoolean()).isTrue();
    assertThat(data(read(s.student(), catalog + "/" + s.assignmentId()), 200)).isEqualTo(card);
    JsonNode resumed = data(start(s.student(), s.assignmentId()), 200);
    assertThat(resumed.path("attemptId")).isEqualTo(started.path("attemptId"));
    assertThat(resumed.path("attemptNumber").asInt()).isEqualTo(1);
    assertThat(countAttempts(s.assignmentId())).isEqualTo(1);

    at(deadline);
    JsonNode ended = data(read(s.student(), catalog + "?status=OPEN"), 200).path("items").get(0);
    assertThat(ended.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(ended.path("startable").asBoolean()).isFalse();
    assertThat(ended.path("resumable").asBoolean()).isFalse();
    problem(start(s.student(), s.assignmentId()), 409, "ATTEMPT_LIMIT_EXCEEDED");
  }

  @Test
  void persistsTheShuffledOrderAndNeverReordersTrueFalseOptions() throws Exception {
    Scenario s = mixedQuestionScenario();
    doReturn(new Random(1)).when(random).generator();
    at(NOW);
    JsonNode started = data(start(s.student(), s.assignmentId()), 201);
    UUID id = UUID.fromString(started.path("attemptId").asString());
    JsonNode items = started.path("items");
    List<UUID> publicationOrder =
        jdbc.queryForList(
            """
        SELECT question_id FROM assessment.assessment_publication_items
        WHERE publication_id=? ORDER BY position
        """,
            UUID.class,
            s.publicationId());
    List<UUID> presentedOrder =
        items
            .valueStream()
            .map(item -> UUID.fromString(item.path("questionId").asString()))
            .toList();
    assertThat(presentedOrder)
        .hasSize(3)
        .containsExactlyInAnyOrderElementsOf(publicationOrder)
        .isNotEqualTo(publicationOrder);

    List<Map<String, Object>> persisted =
        jdbc.queryForList(
            """
        SELECT position, question_id, answer_order::text FROM attempt.attempt_items
        WHERE attempt_id=? ORDER BY position
        """,
            id);
    assertThat(persisted).hasSize(3);
    List<String> originalKeys = List.of("A", "B", "C", "D");
    int shuffledMultipleChoice = 0;
    for (int index = 0; index < persisted.size(); index++) {
      JsonNode item = items.get(index);
      Map<String, Object> row = persisted.get(index);
      List<String> presentedKeys =
          item.path("options")
              .valueStream()
              .map(option -> option.path("itemKey").asString())
              .toList();
      List<String> storedKeys =
          json.readTree((String) row.get("answer_order"))
              .valueStream()
              .map(JsonNode::asString)
              .toList();
      assertThat(item.path("position").asInt()).isEqualTo(index + 1).isEqualTo(row.get("position"));
      assertThat(presentedOrder.get(index)).isEqualTo(row.get("question_id"));
      assertThat(presentedKeys)
          .isEqualTo(storedKeys)
          .containsExactlyInAnyOrderElementsOf(originalKeys);
      if (item.path("type").asString().equals("TRUE_FALSE")) {
        assertThat(presentedKeys).containsExactlyElementsOf(originalKeys);
      } else if (item.path("type").asString().equals("MULTIPLE_CHOICE")
          && !presentedKeys.equals(originalKeys)) {
        shuffledMultipleChoice++;
      }
    }
    assertThat(items.valueStream().map(item -> item.path("type").asString()).toList())
        .containsExactlyInAnyOrder("MULTIPLE_CHOICE", "TRUE_FALSE", "MULTIPLE_CHOICE");
    assertThat(shuffledMultipleChoice).isPositive();
    assertThat(data(start(s.student(), s.assignmentId()), 200).path("items")).isEqualTo(items);
    assertThat(data(read(s.student(), PATH + "/" + id), 200).path("items")).isEqualTo(items);
    assertThat(data(read(s.student(), PATH + "/" + id), 200).path("items")).isEqualTo(items);
  }

  @Test
  void derivesExpiryOnReadAndCommitsExpiryWhenNoAttemptsRemain() throws Exception {
    Scenario s = scenario(1, 60, -10, 1800);
    at(NOW);
    JsonNode started = data(start(s.student(), s.assignmentId()), 201);
    UUID attempt = UUID.fromString(started.path("attemptId").asString());
    String rows = "SELECT to_jsonb(a)::text FROM attempt.attempts a WHERE id=?";
    String before = jdbc.queryForObject(rows, String.class, attempt);
    Instant deadline = Instant.parse(started.path("deadline").asString());
    at(deadline);
    JsonNode expired = data(read(s.student(), PATH + "/" + attempt), 200);
    assertThat(expired.path("status").asString()).isEqualTo("EXPIRED");
    assertThat(expired.path("items")).isEqualTo(started.path("items"));
    assertThat(jdbc.queryForObject(rows, String.class, attempt)).isEqualTo(before);
    problem(start(s.student(), s.assignmentId()), 409, "ATTEMPT_LIMIT_EXCEEDED");
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM attempt.attempts WHERE id=?", String.class, attempt))
        .isEqualTo("EXPIRED");
    assertThat(data(read(s.student(), PATH + "/" + attempt), 200)).isEqualTo(expired);
    assertThat(countAttempts(s.assignmentId())).isEqualTo(1);

    JsonNode catalog = data(read(s.student(), "/api/v1/student-assignments?status=OPEN"), 200);
    JsonNode exhausted =
        catalog
            .path("items")
            .valueStream()
            .filter(
                item -> item.path("assignmentId").asString().equals(s.assignmentId().toString()))
            .findFirst()
            .orElseThrow();
    assertThat(exhausted.path("status").asString()).isEqualTo("COMPLETED");
    assertThat(exhausted.path("attemptsUsed").asInt()).isEqualTo(1);
    assertThat(exhausted.path("attemptsRemaining").asInt()).isZero();
    assertThat(exhausted.path("startable").asBoolean()).isFalse();
  }

  @Test
  void aSupplementaryAssignmentHasItsOwnLimitForTheSameAssessment() throws Exception {
    Scenario s = scenario(1, 0, -10, 1800, true);
    UUID historicalAssignment = UUID.randomUUID();
    // TM-59 prevents assigning the same assessment twice to one student through its API.
    // Seed historical attempt data to prove TM-61 does not count per assessment.
    jdbc.update(
        """
        INSERT INTO attempt.attempts (
          id, workspace_id, assignment_id, assessment_id, publication_id,
          policy_version, items_version, student_id, attempt_number, max_attempts, status,
          started_at, deadline, window_opens_at, window_closes_at, duration_seconds,
          shuffle_questions, shuffle_answers
        )
        SELECT ?, a.workspace_id, ?, a.assessment_id, a.publication_id,
          p.policy_version, p.items_version, ?, 1, 1, 'EXPIRED',
          a.opens_at, a.opens_at + interval '1 second', a.opens_at, a.closes_at, 1, true, true
        FROM assessment.assessment_assignments a
        JOIN assessment.assessment_publications p
          ON p.workspace_id = a.workspace_id AND p.id = a.publication_id
        WHERE a.id = ?
        """,
        UUID.randomUUID(),
        historicalAssignment,
        s.student().id(),
        s.assignmentId());
    at(NOW);
    JsonNode next = data(start(s.student(), s.assignmentId()), 201);
    assertThat(next.path("attemptNumber").asInt()).isEqualTo(1);
    assertThat(countAttempts(historicalAssignment)).isEqualTo(1);
    assertThat(countAttempts(s.assignmentId())).isEqualTo(1);
  }

  private void assertDenied(Actor actor, UUID attempt) throws Exception {
    problem(start(actor, attempt), 403, "ASSESSMENT_ACCESS_DENIED");
    problem(read(actor, PATH + "/" + attempt), 403, "ASSESSMENT_ACCESS_DENIED");
  }

  private void assertPrivate(JsonNode data) {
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
            "rubric")) {
      assertThat(data.findValues(field)).as(field).isEmpty();
    }
  }
}
