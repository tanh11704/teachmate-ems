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

      Flyway.configure().dataSource(source).target("202612110001").load().migrate();
      UUID unlisted = UUID.randomUUID();
      jdbc.update(
          """
          INSERT INTO questionbank.question_packs (workspace_id, id, draft, updated_at)
          VALUES (?, ?, '{"status":"REVIEW","items":[]}', now())
          """,
          workspace,
          unlisted);
      insertListing(jdbc, workspace, pack, actor, "PUBLISHED");
      insertListing(jdbc, workspace, unlisted, actor, "UNLISTED");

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
      assertThat(
              jdbc.queryForList(
                  """
          SELECT coverage FROM marketplace.question_pack_listings
          WHERE workspace_id=? AND grade_level IS NULL ORDER BY status
          """,
                  String.class,
                  workspace))
          .containsExactly("Đạo hàm", "Đạo hàm");
    }
  }

  private static void insertListing(
      JdbcTemplate jdbc, UUID workspace, UUID pack, UUID actor, String status) {
    jdbc.update(
        """
        INSERT INTO questionbank.question_pack_versions
          (workspace_id, pack_id, pack_version, published_at, snapshot)
        VALUES (?, ?, 1, now(), '{"coverage":"Đạo hàm"}')
        """,
        workspace,
        pack);
    boolean unlisted = status.equals("UNLISTED");
    jdbc.update(
        """
        WITH listing AS (
          INSERT INTO marketplace.question_pack_listings
            (workspace_id, pack_id, pack_version, title, subject, question_count, cover_media_id,
             status, current_price_version, published_by, published_at, updated_at,
             unlisted_by, unlisted_at, unlist_reason)
          VALUES (?, ?, 1, 'Gói mẫu', 'Toán', 1, gen_random_uuid(), ?, 1, ?, now(), now(),
            ?, CASE WHEN ? THEN now() END, ?)
          RETURNING workspace_id, pack_id, published_by
        )
        INSERT INTO marketplace.question_pack_price_versions
          (id, workspace_id, pack_id, version, amount, currency, license_type,
           license_terms, created_by, created_at)
        SELECT gen_random_uuid(), workspace_id, pack_id, 1, 99000, 'VND', 'STANDARD',
          'Dùng trong lớp', published_by, now() FROM listing
        """,
        workspace,
        pack,
        status,
        actor,
        unlisted ? actor : null,
        unlisted,
        unlisted ? "Gỡ gói mẫu" : null);
  }
}
