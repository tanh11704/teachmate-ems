package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

class AttemptMigrationTests extends AttemptApiFixture {
  @Autowired Flyway flyway;

  @Test
  void personalDeadlineMustMatchAuditedSecondsAndTheOriginalStartWindow() throws Exception {
    Scenario s = scenario(2, 600, -60, 300);
    at(NOW);
    String resource =
        s.assessmentPath()
            + "/assignments/"
            + s.assignmentId()
            + "/recipients/"
            + s.student().id()
            + "/accommodation";
    data(call(s.teacher(), put(resource), Map.of("extraTimeSeconds", 600, "reason", "Lý do")), 200);
    UUID existing =
        UUID.fromString(
            data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString());
    String copy =
        """
        INSERT INTO attempt.attempts (id, workspace_id, assignment_id, assessment_id, publication_id,
          policy_version, items_version, student_id, attempt_number, max_attempts, status, started_at,
          deadline, window_opens_at, window_closes_at, duration_seconds, shuffle_questions,
          shuffle_answers, accommodation_revision_id, extra_time_seconds)
        SELECT ?, workspace_id, assignment_id, assessment_id, publication_id, policy_version,
          items_version, student_id, 2, max_attempts, 'EXPIRED',
          started_at + make_interval(secs => ?), deadline + make_interval(secs => ?),
          window_opens_at, window_closes_at, duration_seconds, shuffle_questions,
          shuffle_answers, accommodation_revision_id, extra_time_seconds + ?
        FROM attempt.attempts WHERE id = ?
        """;
    assertThatThrownBy(() -> jdbc.update(copy, UUID.randomUUID(), 0, 1, 0, existing))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("attempt_personal_deadline_valid");
    assertThatThrownBy(() -> jdbc.update(copy, UUID.randomUUID(), 0, 1, 1, existing))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("attempt_extra_time_valid");
    assertThatThrownBy(() -> jdbc.update(copy, UUID.randomUUID(), 0, -1, -1, existing))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("attempt_accommodation_revision_scope");
    assertThatThrownBy(() -> jdbc.update(copy, UUID.randomUUID(), 300, 0, 0, existing))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("check constraint");
    assertThat(jdbc.update(copy, UUID.randomUUID(), 0, 0, 0, existing)).isEqualTo(1);
  }

  @Test
  void migrationValidatesAndPreservesSnapshotAndTerminalState() throws Exception {
    assertThat(flyway.info().applied())
        .anySatisfy(
            migration -> assertThat(migration.getVersion().getVersion()).isEqualTo("202612090001"));
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    Scenario s = scenario(1, 0, -10, 600);
    at(NOW);
    UUID id =
        UUID.fromString(
            data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString());
    assertImmutable("UPDATE attempt.attempt_items SET answer_order='[]' WHERE attempt_id=?", id);
    assertImmutable("DELETE FROM attempt.attempt_items WHERE attempt_id=?", id);
    assertImmutable(
        "UPDATE attempt.attempts SET started_at=started_at + interval '1 second' WHERE id=?", id);
    assertImmutable(
        "UPDATE attempt.attempts SET deadline=deadline - interval '1 second' WHERE id=?", id);
    assertImmutable("DELETE FROM attempt.attempts WHERE id=?", id);
    assertThat(jdbc.update("UPDATE attempt.attempts SET status='EXPIRED' WHERE id=?", id))
        .isEqualTo(1);
    assertThatThrownBy(
            () -> jdbc.update("UPDATE attempt.attempts SET status='IN_PROGRESS' WHERE id=?", id))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("Invalid attempt status transition");
  }

  @Test
  void answerForeignKeyRequiresASnapshotItemAndAllowsSqlNull() throws Exception {
    assertThat(flyway.info().applied())
        .anySatisfy(
            migration -> assertThat(migration.getVersion().getVersion()).isEqualTo("202612100001"));
    Scenario s = scenario(1, 0, -10, 600);
    at(NOW);
    UUID attempt =
        UUID.fromString(
            data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString());
    String insert =
        """
        INSERT INTO attempt.attempt_answers (workspace_id, attempt_id, question_id, answer, updated_at)
        VALUES (?, ?, ?, CAST(? AS jsonb), CURRENT_TIMESTAMP)
        """;
    UUID workspace = s.teacher().workspaceId();
    UUID question = UUID.fromString(s.question());
    assertThatThrownBy(() -> jdbc.update(insert, workspace, attempt, UUID.randomUUID(), null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("foreign key");
    assertThatThrownBy(
            () -> jdbc.update(insert, s.student().workspaceId(), attempt, question, null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("foreign key");
    assertThatThrownBy(() -> jdbc.update(insert, workspace, attempt, question, "null"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("check constraint");
    assertThat(jdbc.update(insert, workspace, attempt, question, null)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM attempt.attempt_answers WHERE attempt_id=? AND answer IS NULL",
                Integer.class,
                attempt))
        .isEqualTo(1);
  }

  @Test
  void scoreAndReleaseRowsAreAppendOnly() throws Exception {
    assertThat(flyway.info().applied())
        .anySatisfy(
            migration -> assertThat(migration.getVersion().getVersion()).isEqualTo("202612130002"));
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    Scenario s = scoringScenario("MANUAL_RELEASE", "SCORE_ONLY", false);
    at(NOW);
    UUID id =
        UUID.fromString(
            data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString());
    data(
        call(
            s.student(),
            post(PATH + "/" + id + "/submit").header("Idempotency-Key", UUID.randomUUID()),
            Map.of("answerVersions", Map.of())),
        200);
    data(
        call(
            s.teacher(),
            post(s.assessmentPath() + "/assignments/" + s.assignmentId() + "/feedback-release"),
            Map.of()),
        201);

    assertImmutable(
        "UPDATE attempt.attempt_scores SET auto_score=auto_score WHERE attempt_id=?", id);
    assertImmutable("DELETE FROM attempt.attempt_scores WHERE attempt_id=?", id);
    assertImmutable("UPDATE attempt.attempt_item_results SET score=score WHERE attempt_id=?", id);
    assertImmutable("DELETE FROM attempt.attempt_item_results WHERE attempt_id=?", id);
    assertImmutable(
        "UPDATE attempt.feedback_releases SET released_at=released_at WHERE assignment_id=?",
        s.assignmentId());
    assertImmutable(
        "DELETE FROM attempt.feedback_releases WHERE assignment_id=?", s.assignmentId());
  }

  private void assertImmutable(String sql, UUID attemptId) {
    assertThatThrownBy(() -> jdbc.update(sql, attemptId))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("Attempt snapshots are immutable");
  }
}
