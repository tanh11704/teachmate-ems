package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

class QuestionRepetitionMigrationTests {
  @Test
  void migratesExistingImmutableSnapshotsWithoutUpdatingRowsAndEnforcesRepetitionConstraints() {
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      DriverManagerDataSource source =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      Flyway.configure().dataSource(source).target("202610180004").load().migrate();
      JdbcTemplate jdbc = new JdbcTemplate(source);
      UUID workspace = UUID.randomUUID();
      UUID teacher = UUID.randomUUID();
      UUID assessment = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO organization.workspaces(id,name,type) VALUES (?,'Migration test','PERSONAL')",
          workspace);
      jdbc.update(
          "INSERT INTO identity.accounts(id,email,password_hash) VALUES (?,'migration@example.test','test-placeholder')",
          teacher);
      TransactionTemplate transaction =
          new TransactionTemplate(new DataSourceTransactionManager(source));
      transaction.executeWithoutResult(
          status -> {
            jdbc.update(
                "INSERT INTO assessment.assessments(id,workspace_id,title,current_version) VALUES (?,?,'Migration test',1)",
                assessment,
                workspace);
            jdbc.update(
                """
            INSERT INTO assessment.policy_snapshots(id,workspace_id,assessment_id,version,duration_seconds,max_attempts,
              feedback_release_mode,feedback_detail_level,shuffle_questions,shuffle_answers,opens_at,closes_at,
              reconnect_grace_seconds,created_by,created_at)
            VALUES (?,?,?,1,3600,1,'AFTER_WINDOW_CLOSE','SCORE_ONLY',false,false,
              '2026-10-01T00:00:00Z','2026-10-01T02:00:00Z',0,?,now())
            """,
                UUID.randomUUID(),
                workspace,
                assessment,
                teacher);
          });
      Flyway.configure().dataSource(source).load().migrate();
      assertThat(
              jdbc.queryForObject(
                  "SELECT repetition_mode FROM assessment.policy_snapshots WHERE assessment_id=?",
                  String.class,
                  assessment))
          .isEqualTo("ALLOW_REPEAT");
      assertThat(
              jdbc.queryForMap(
                      "SELECT repetition_unseen_percent,min_reuse_interval_days,max_exposures_per_student FROM assessment.policy_snapshots WHERE assessment_id=?",
                      assessment)
                  .values())
          .containsOnlyNulls();
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "UPDATE assessment.policy_snapshots SET max_attempts=2 WHERE assessment_id=?",
                      assessment))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "DELETE FROM assessment.policy_snapshots WHERE assessment_id=?", assessment))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      for (String values :
          new String[] {
            "'MIXED',NULL,NULL,NULL",
            "'ALLOW_REPEAT',70,NULL,NULL",
            "'UNSEEN_ONLY',NULL,0,NULL",
            "'ALLOW_REPEAT',NULL,-1,NULL",
            "'ALLOW_REPEAT',NULL,366,NULL",
            "'ALLOW_REPEAT',NULL,NULL,0",
            "'ALLOW_REPEAT',NULL,NULL,101"
          }) {
        assertThatThrownBy(
                () ->
                    jdbc.update(
                        """
            INSERT INTO assessment.policy_snapshots(id,workspace_id,assessment_id,version,duration_seconds,max_attempts,
              feedback_release_mode,feedback_detail_level,shuffle_questions,shuffle_answers,opens_at,closes_at,
              reconnect_grace_seconds,created_by,created_at,repetition_mode,repetition_unseen_percent,min_reuse_interval_days,max_exposures_per_student)
            VALUES (?,?,?,2,3600,1,'AFTER_WINDOW_CLOSE','SCORE_ONLY',false,false,
              '2026-10-01T00:00:00Z','2026-10-01T02:00:00Z',0,?,now(),
            """
                            + values
                            + ")",
                        UUID.randomUUID(),
                        workspace,
                        assessment,
                        teacher))
            .isInstanceOf(org.springframework.dao.DataAccessException.class);
      }
    }
  }
}
