package com.ems.teachmate.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

class AttemptMigrationTests extends AttemptApiFixture {
  @Autowired Flyway flyway;

  @Test
  void migrationValidatesAndOnlyAllowsExpiration() throws Exception {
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

  private void assertImmutable(String sql, UUID attemptId) {
    assertThatThrownBy(() -> jdbc.update(sql, attemptId))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("Attempt snapshots are immutable");
  }
}
