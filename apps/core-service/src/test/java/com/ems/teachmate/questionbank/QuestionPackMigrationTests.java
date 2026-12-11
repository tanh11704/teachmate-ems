package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class QuestionPackMigrationTests {
  @Test
  void upgradesExistingQuestionPackAuditAndAddsTheReviewerPermission() {
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      DriverManagerDataSource source =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      Flyway.configure().dataSource(source).target("202612090900").load().migrate();
      JdbcTemplate jdbc = new JdbcTemplate(source);
      assertThat(
              jdbc.queryForList(
                  """
          SELECT conname FROM pg_constraint
          WHERE conrelid='questionbank.question_pack_audit'::regclass AND contype='c'
          """,
                  String.class))
          .contains("question_pack_audit_action_check", "question_pack_audit_check");

      UUID workspace = UUID.fromString("00000000-0000-4000-8000-000000000001");
      UUID actor = UUID.randomUUID();
      UUID pack = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-hash')",
          actor,
          actor + "@example.test");
      jdbc.update(
          """
          INSERT INTO questionbank.question_packs (workspace_id, id, draft, updated_at)
          VALUES (?, ?, '{"status":"DRAFT","items":[]}', now())
          """,
          workspace,
          pack);
      jdbc.update(
          """
          INSERT INTO questionbank.question_pack_audit
            (workspace_id, pack_id, actor_id, occurred_at, action, draft_revision)
          VALUES (?, ?, ?, now(), 'DRAFT_CREATED', 1)
          """,
          workspace,
          pack,
          actor);

      Flyway upgraded = Flyway.configure().dataSource(source).load();
      upgraded.migrate();
      assertThat(upgraded.validateWithResult().validationSuccessful).isTrue();
      assertThat(
              jdbc.queryForObject(
                  """
          SELECT action FROM questionbank.question_pack_audit WHERE workspace_id=? AND pack_id=?
          """,
                  String.class,
                  workspace,
                  pack))
          .isEqualTo("DRAFT_CREATED");
      assertThat(
              jdbc.queryForObject(
                  """
          SELECT count(*) FROM identity.role_permissions
          WHERE role='SYSTEM_ADMIN' AND permission_code='QUESTION_PACK_REVIEW'
          """,
                  Integer.class))
          .isEqualTo(1);
    }
  }
}
