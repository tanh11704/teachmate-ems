package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class AttemptMigrationTests extends AttemptApiFixture {
  @Autowired Flyway flyway;
  @Autowired PostgreSQLContainer postgres;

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
            migration -> assertThat(migration.getVersion().getVersion()).isEqualTo("202612130004"));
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

  @Test
  void regradeGuardsProtectEveryAppendOnlyRowAndFeedbackTransition() throws Exception {
    Scenario s = scenario(1, 0, -10, 600);
    String attempt = started(s);
    UUID id = UUID.fromString(attempt);
    data(
        call(
            s.student(),
            put(PATH + "/" + id + "/answers/" + s.question()),
            Map.of("selectedKey", "C", "expectedVersion", 0)),
        200);
    data(submit(s.student(), attempt, UUID.randomUUID(), Map.of(s.question(), 1)), 200);
    data(
        call(
            s.student(),
            post(PATH + "/" + id + "/questions/" + s.question() + "/feedback"),
            Map.of("category", "WRONG_ANSWER_KEY", "comment", "Đáp án có thể sai.")),
        201);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE attempt.question_feedback SET comment = 'Mới' WHERE attempt_id = ?",
                    id))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("Question feedback is immutable");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        UPDATE attempt.question_feedback SET status = 'DISMISSED', closed_at = CURRENT_TIMESTAMP, closed_by = ?,
          comment = 'Mới' WHERE attempt_id = ?
        """,
                    s.teacher().id(),
                    id))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("Question feedback is immutable");
    String copy =
        """
        INSERT INTO attempt.attempt_item_results
          (workspace_id, attempt_id, score_version, question_id, question_version, position,
           question_type, raw_answer, normalized_answer, outcome, score, max_score, key_version)
        SELECT workspace_id, attempt_id, score_version, question_id, question_version, position,
           question_type, raw_answer, normalized_answer, outcome, score, max_score, question_version
        FROM attempt.attempt_item_results WHERE attempt_id = ? AND score_version = 1
        """;
    assertThatThrownBy(() -> jdbc.update(copy, id))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("key_version_check");

    data(
        call(
            s.teacher(),
            patch("/api/v1/questions/" + s.question()),
            Map.of(
                "content",
                "Phân số nào lớn hơn?",
                "type",
                "MULTIPLE_CHOICE",
                "subject",
                "Toán",
                "expectedTimeSeconds",
                60,
                "cognitiveLevel",
                "NHAN_BIET",
                "conceptIds",
                List.of(s.concept()),
                "expectedVersion",
                2,
                "answerItems",
                List.of(
                    Map.of("itemKey", "A", "content", "1/2", "correct", false),
                    Map.of("itemKey", "B", "content", "1/3", "correct", false),
                    Map.of("itemKey", "C", "content", "1/4", "correct", true),
                    Map.of("itemKey", "D", "content", "1/5", "correct", false)))),
        200);
    String assignment = s.assessmentPath() + "/assignments/" + s.assignmentId();
    data(
        call(
            s.teacher(),
            post(assignment + "/regrades"),
            Map.of("questionId", s.question(), "correctedVersion", 3, "reason", "Sửa đáp án.")),
        201);

    assertImmutable(
        "UPDATE attempt.regrades SET reason = reason WHERE assignment_id = ?", s.assignmentId());
    assertImmutable("DELETE FROM attempt.regrades WHERE assignment_id = ?", s.assignmentId());
    assertImmutable(
        "UPDATE attempt.regrade_changes SET new_score = new_score WHERE attempt_id = ?", id);
    assertImmutable("DELETE FROM attempt.regrade_changes WHERE attempt_id = ?", id);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        UPDATE questionbank.question_publication_corrections SET reason = reason WHERE publication_id = ?
        """,
                    s.publicationId()))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("Question history is immutable");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        DELETE FROM questionbank.question_publication_corrections WHERE publication_id = ?
        """,
                    s.publicationId()))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("Question history is immutable");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        UPDATE attempt.question_feedback SET status = 'DISMISSED', regrade_id = NULL WHERE attempt_id = ?
        """,
                    id))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("Question feedback is immutable");
    assertThatThrownBy(
            () -> jdbc.update("DELETE FROM attempt.question_feedback WHERE attempt_id = ?", id))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("Question feedback is immutable");
  }

  @Test
  void migratesOnTopOfOriginalScoreSchema() {
    String database = "tm143_" + UUID.randomUUID().toString().replace("-", "");
    jdbc.execute("CREATE DATABASE " + database);
    try {
      DriverManagerDataSource target =
          new DriverManagerDataSource(
              "jdbc:postgresql://"
                  + postgres.getHost()
                  + ":"
                  + postgres.getFirstMappedPort()
                  + "/"
                  + database,
              postgres.getUsername(),
              postgres.getPassword());
      Flyway baseline = Flyway.configure().dataSource(target).target("202612130004").load();
      baseline.migrate();
      assertThat(baseline.info().current().getVersion().getVersion()).isEqualTo("202612130004");
      Flyway upgrade = Flyway.configure().dataSource(target).load();
      upgrade.migrate();
      assertThat(upgrade.info().applied())
          .extracting(migration -> migration.getVersion().getVersion())
          .contains("202612131000", "202612131001", "202612131002");
      assertThat(upgrade.validateWithResult().validationSuccessful).isTrue();
      assertThat(flyway.info().applied())
          .extracting(migration -> migration.getVersion().getVersion())
          .contains("202612131000", "202612131001", "202612131002");
      assertThat(
              new JdbcTemplate(target)
                  .queryForObject(
                      """
          SELECT is_nullable FROM information_schema.columns
          WHERE table_schema = 'attempt' AND table_name = 'attempt_item_results' AND column_name = 'key_version'
          """,
                      String.class))
          .isEqualTo("YES");
    } finally {
      jdbc.execute("DROP DATABASE " + database);
    }
  }

  private void assertImmutable(String sql, UUID attemptId) {
    assertThatThrownBy(() -> jdbc.update(sql, attemptId))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("Attempt snapshots are immutable");
  }
}
