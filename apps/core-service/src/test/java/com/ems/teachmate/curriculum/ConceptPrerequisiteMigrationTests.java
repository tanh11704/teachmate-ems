package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class ConceptPrerequisiteMigrationTests {
  @Test
  void backfillsExistingSameSubjectEdgesWithoutChangingThem() {
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      Flyway baseline =
          Flyway.configure()
              .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
              .target("202612120001")
              .load();
      baseline.migrate();
      JdbcTemplate jdbc =
          new JdbcTemplate(
              new DriverManagerDataSource(
                  postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
      UUID actor = UUID.randomUUID();
      UUID workspace = UUID.randomUUID();
      UUID subject = UUID.randomUUID();
      UUID chapter = UUID.randomUUID();
      UUID lesson = UUID.randomUUID();
      UUID concept = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-hash')",
          actor,
          "upgrade-" + actor + "@example.test");
      jdbc.update(
          "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Upgrade test', 'PERSONAL')",
          workspace);
      jdbc.update(
          """
          INSERT INTO curriculum.subjects (id, workspace_id, name, grade_level, status, created_by)
          VALUES (?, ?, 'Toán', 'Lớp 10', 'ACTIVE', ?)
          """,
          subject,
          workspace,
          actor);
      jdbc.update(
          """
          INSERT INTO curriculum.topics (id, workspace_id, subject_id, kind, name, sort_order, created_by)
          VALUES (?, ?, ?, 'CHAPTER', 'Chương 1', 0, ?)
          """,
          chapter,
          workspace,
          subject,
          actor);
      jdbc.update(
          """
          INSERT INTO curriculum.topics (id, workspace_id, subject_id, parent_id, kind, name, sort_order, created_by)
          VALUES (?, ?, ?, ?, 'LESSON', 'Bài 1', 0, ?)
          """,
          lesson,
          workspace,
          subject,
          chapter,
          actor);
      jdbc.update(
          """
          INSERT INTO curriculum.concepts (id, workspace_id, subject_id, topic_id, name, sort_order, created_by)
          VALUES (?, ?, ?, ?, 'Mệnh đề', 0, ?)
          """,
          concept,
          workspace,
          subject,
          lesson,
          actor);

      UUID dependent = UUID.randomUUID();
      jdbc.update(
          """
          INSERT INTO curriculum.concepts (id, workspace_id, subject_id, topic_id, name, sort_order, created_by)
          VALUES (?, ?, ?, ?, 'Tích phân', 1, ?)
          """,
          dependent,
          workspace,
          subject,
          lesson,
          actor);
      jdbc.update(
          """
          INSERT INTO curriculum.concept_prerequisites
          (workspace_id, subject_id, prerequisite_id, concept_id, created_by, created_at)
          VALUES (?, ?, ?, ?, ?, now())
          """,
          workspace,
          subject,
          concept,
          dependent,
          actor);

      Flyway upgrade =
          Flyway.configure()
              .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
              .target("202612120002")
              .load();
      assertThat(upgrade.migrate().migrationsExecuted).isEqualTo(1);
      assertThat(upgrade.validateWithResult().validationSuccessful).isTrue();
      assertThat(
              jdbc.queryForObject(
                  "SELECT prerequisite_subject_id FROM curriculum.concept_prerequisites WHERE concept_id = ? AND prerequisite_id = ?",
                  UUID.class,
                  dependent,
                  concept))
          .isEqualTo(subject);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM curriculum.concept_prerequisites WHERE workspace_id = ? AND subject_id = prerequisite_subject_id",
                  Integer.class,
                  workspace))
          .isEqualTo(1);
      assertThat(upgrade.migrate().migrationsExecuted).isZero();
    }
  }
}
