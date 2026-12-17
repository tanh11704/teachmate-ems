package com.ems.teachmate.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.analytics.application.port.in.StudentTwinIngestion;
import com.ems.teachmate.attempt.AttemptApiFixture;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class StudentTwinMigrationTests extends AttemptApiFixture {
  @Autowired Flyway flyway;
  @Autowired StudentTwinIngestion ingestion;

  @Test
  void migrationKeepsEvidenceAndStateImmutableAndConstrainsMastery() throws Exception {
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    Scenario s = scenario(1, 0, -60, 600);
    String attempt = started(s);
    data(submit(s.student(), attempt, UUID.randomUUID(), Map.of()), 200);
    UUID id = UUID.fromString(attempt);
    UUID workspace = s.teacher().workspaceId();
    UUID event = UUID.randomUUID();
    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<?> first = executor.submit(() -> ingestion.ingest(event, workspace, id, 1, "test"));
      Future<?> duplicate =
          executor.submit(() -> ingestion.ingest(event, workspace, id, 1, "test"));
      first.get(10, TimeUnit.SECONDS);
      duplicate.get(10, TimeUnit.SECONDS);
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM analytics.twin_evidence WHERE attempt_id=?",
                Integer.class,
                id))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM analytics.twin_concept_states WHERE trigger_attempt_id=?",
                Integer.class,
                id))
        .isEqualTo(1);

    for (String sql :
        List.of(
            "UPDATE analytics.twin_evidence SET earned_score=1 WHERE attempt_id=?",
            "DELETE FROM analytics.twin_evidence WHERE attempt_id=?",
            "UPDATE analytics.twin_concept_states SET attempt_count=0 WHERE trigger_attempt_id=?",
            "DELETE FROM analytics.twin_concept_states WHERE trigger_attempt_id=?")) {
      assertThatThrownBy(() -> jdbc.update(sql, id))
          .hasMessageContaining("Student Twin history is immutable");
    }
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
        INSERT INTO analytics.twin_concept_states(workspace_id, classroom_id, student_id, concept_id,
          revision, maturity, policy_version, attempt_count, valid_item_count, mastery_estimate, as_of,
          computed_at, trigger_attempt_id)
        SELECT workspace_id, classroom_id, student_id, concept_id, revision + 1, maturity, policy_version,
          attempt_count, valid_item_count, 0.5, as_of, computed_at, trigger_attempt_id
        FROM analytics.twin_concept_states WHERE trigger_attempt_id=?
        """,
                    id))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("check constraint");
  }
}
