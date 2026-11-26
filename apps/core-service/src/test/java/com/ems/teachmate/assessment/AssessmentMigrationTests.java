package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;

import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class AssessmentMigrationTests {
  @Container
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @Test
  void upgradesExistingDraftUsingOriginalOwnerWithoutMutatingSnapshots() {
    DriverManagerDataSource source =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(source).target("202610270002").load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(source);
    UUID workspace = UUID.randomUUID();
    UUID owner = UUID.randomUUID();
    UUID editor = UUID.randomUUID();
    UUID assessment = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces(id,name,type) VALUES (?,'Migration test','PERSONAL')",
        workspace);
    jdbc.update(
        "INSERT INTO identity.accounts(id,email) VALUES (?,?), (?,?)",
        owner,
        "migration-owner@example.test",
        editor,
        "migration-editor@example.test");
    new TransactionTemplate(new DataSourceTransactionManager(source))
        .executeWithoutResult(
            status -> {
              jdbc.update(
                  "INSERT INTO assessment.assessments(id,workspace_id,title,current_version) VALUES (?,?,'Existing draft',2)",
                  assessment,
                  workspace);
              for (int version : new int[] {1, 2}) {
                jdbc.update(
                    """
                    INSERT INTO assessment.policy_snapshots
                      (id,workspace_id,assessment_id,version,duration_seconds,max_attempts,
                       feedback_release_mode,feedback_detail_level,shuffle_questions,shuffle_answers,
                       opens_at,closes_at,reconnect_grace_seconds,created_by,created_at)
                    VALUES (?,?,?,?,900,1,'AFTER_WINDOW_CLOSE','SCORE_ONLY',false,false,
                            '2026-10-28T01:00:00Z','2026-10-28T03:00:00Z',120,?,now())
                    """,
                    UUID.randomUUID(),
                    workspace,
                    assessment,
                    version,
                    version == 1 ? owner : editor);
              }
            });
    Map<String, Object> before =
        jdbc.queryForMap(
            "SELECT * FROM assessment.policy_snapshots WHERE workspace_id=? AND assessment_id=? AND version=1",
            workspace,
            assessment);

    Flyway upgraded = Flyway.configure().dataSource(source).target("202610280001").load();
    assertThat(upgraded.migrate().migrationsExecuted).isEqualTo(1);
    assertThat(upgraded.validateWithResult().validationSuccessful).isTrue();
    assertThat(upgraded.migrate().migrationsExecuted).isZero();
    Map<String, Object> stored =
        jdbc.queryForMap(
            "SELECT type,status,owner_id,current_version FROM assessment.assessments WHERE workspace_id=? AND id=?",
            workspace,
            assessment);
    assertThat(stored)
        .containsEntry("type", "QUIZ")
        .containsEntry("status", "DRAFT")
        .containsEntry("owner_id", owner)
        .containsEntry("current_version", 2);
    assertThat(
            jdbc.queryForMap(
                "SELECT * FROM assessment.policy_snapshots WHERE workspace_id=? AND assessment_id=? AND version=1",
                workspace,
                assessment))
        .isEqualTo(before);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE assessment.policy_snapshots SET duration_seconds=0 WHERE workspace_id=? AND assessment_id=? AND version=1",
                    workspace,
                    assessment))
        .isInstanceOf(DataAccessException.class);
    assertThat(
            jdbc.queryForObject(
                """
        SELECT count(*) FROM information_schema.columns
        WHERE table_schema='assessment' AND table_name='assessments'
          AND column_name IN ('type','status','owner_id')
          AND column_default IS NULL AND is_nullable='NO'
        """,
                Integer.class))
        .isEqualTo(3);
    Flyway latest = Flyway.configure().dataSource(source).load();
    assertThat(latest.migrate().migrationsExecuted).isGreaterThan(0);
    assertThat(latest.validateWithResult().validationSuccessful).isTrue();
    assertThat(latest.migrate().migrationsExecuted).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema='assessment' AND table_name IN ('assessment_publications','assessment_publication_items')",
                Integer.class))
        .isEqualTo(2);

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema='assessment' AND table_name IN ('assessment_assignments','assessment_assignment_recipients','assessment_assignment_concepts')",
                Integer.class))
        .isEqualTo(3);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM pg_trigger WHERE tgname IN ('immutable_assessment_assignments','immutable_assessment_assignment_recipients','immutable_assessment_assignment_concepts')",
                Integer.class))
        .isEqualTo(3);
  }
}
