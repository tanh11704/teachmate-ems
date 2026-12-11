package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;

class AttemptConcurrencyTests extends AttemptApiFixture {
  @Test
  void bothDevicesReceiveTheSameLastAttempt() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    at(NOW);
    UUID attempt = race(s, 1);
    assertThat(countAttempts(s.assignmentId())).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM platform.domain_event_outbox
        WHERE event_type='attempt.started' AND aggregate_id=?
        """,
                Integer.class,
                attempt))
        .isEqualTo(1);
  }

  @Test
  void bothDevicesReceiveOnlyOneReplacementForAnExpiredFirstAttempt() throws Exception {
    Scenario s = scenario(2, 60, -10, 600);
    at(NOW);
    UUID first =
        UUID.fromString(
            data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString());
    at(NOW.plusSeconds(60));
    UUID second = race(s, 2);
    assertThat(second).isNotEqualTo(first);
    assertThat(
            jdbc.queryForList(
                """
        SELECT status FROM attempt.attempts WHERE assignment_id=? ORDER BY attempt_number
        """,
                String.class,
                s.assignmentId()))
        .containsExactly("EXPIRED", "IN_PROGRESS");
    assertThatThrownBy(() -> copyAttempt(second, 1, "EXPIRED"))
        .isInstanceOf(DuplicateKeyException.class)
        .hasMessageContaining("attempt_number_unique");
    assertThatThrownBy(() -> copyAttempt(second, 3, "EXPIRED"))
        .isInstanceOf(DataIntegrityViolationException.class);
    at(NOW.plusSeconds(120));
    problem(start(s.student(), s.assignmentId()), 409, "ATTEMPT_LIMIT_EXCEEDED");
    assertThat(countAttempts(s.assignmentId())).isEqualTo(2);
  }

  @Test
  void partialUniqueIndexRejectsASecondLiveRowEvenBelowTheLimit() throws Exception {
    Scenario s = scenario(3, 0, -10, 600);
    at(NOW);
    UUID first =
        UUID.fromString(
            data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString());
    assertThatThrownBy(() -> copyAttempt(first, 2, "IN_PROGRESS"))
        .isInstanceOf(DuplicateKeyException.class)
        .hasMessageContaining("attempt_single_in_progress");
    assertThat(countAttempts(s.assignmentId())).isEqualTo(1);
  }

  private UUID race(Scenario scenario, int attemptNumber) throws Exception {
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch go = new CountDownLatch(1);
    Callable<MockHttpServletResponse> start =
        () -> {
          ready.countDown();
          assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
          return start(scenario.student(), scenario.assignmentId()).andReturn().getResponse();
        };
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<MockHttpServletResponse> first = pool.submit(start);
      Future<MockHttpServletResponse> second = pool.submit(start);
      assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
      go.countDown();
      MockHttpServletResponse a = first.get(20, TimeUnit.SECONDS);
      MockHttpServletResponse b = second.get(20, TimeUnit.SECONDS);
      assertThat(List.of(a.getStatus(), b.getStatus())).containsExactlyInAnyOrder(200, 201);
      JsonNode initial = json.readTree(a.getContentAsByteArray()).path("data");
      JsonNode replay = json.readTree(b.getContentAsByteArray()).path("data");
      assertThat(initial.path("attemptId")).isEqualTo(replay.path("attemptId"));
      assertThat(initial.path("attemptNumber").asInt()).isEqualTo(attemptNumber);
      assertThat(replay.path("attemptNumber").asInt()).isEqualTo(attemptNumber);
      return UUID.fromString(initial.path("attemptId").asString());
    } finally {
      pool.shutdownNow();
    }
  }

  private void copyAttempt(UUID attempt, int number, String status) {
    jdbc.update(
        """
        INSERT INTO attempt.attempts (
          id, workspace_id, assignment_id, assessment_id, publication_id, policy_version,
          items_version, student_id, attempt_number, max_attempts, status, started_at, deadline,
          window_opens_at, window_closes_at, duration_seconds, shuffle_questions, shuffle_answers
        )
        SELECT ?, workspace_id, assignment_id, assessment_id, publication_id, policy_version,
          items_version, student_id, ?, max_attempts, ?, started_at, deadline, window_opens_at,
          window_closes_at, duration_seconds, shuffle_questions, shuffle_answers
        FROM attempt.attempts WHERE id=?
        """,
        UUID.randomUUID(),
        number,
        status,
        attempt);
  }
}
