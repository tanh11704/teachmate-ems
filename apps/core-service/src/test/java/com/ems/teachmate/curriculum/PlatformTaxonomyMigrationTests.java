package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class PlatformTaxonomyMigrationTests {
  @Test
  void freshDatabaseHasProtectedPlatformAndImmutableReleases() {
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      Flyway flyway =
          Flyway.configure()
              .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
              .load();
      flyway.migrate();
      JdbcTemplate jdbc =
          new JdbcTemplate(
              new DriverManagerDataSource(
                  postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
      assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
      assertThat(flyway.migrate().migrationsExecuted).isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT type FROM organization.workspaces WHERE id = '00000000-0000-4000-8000-000000000001'",
                  String.class))
          .isEqualTo("PLATFORM");
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "DELETE FROM organization.workspaces WHERE id = '00000000-0000-4000-8000-000000000001'"))
          .isInstanceOf(DataAccessException.class)
          .hasMessageContaining("Platform workspace cannot be deleted");
      UUID release = UUID.randomUUID();
      UUID node = UUID.randomUUID();
      jdbc.update(
          """
        INSERT INTO curriculum.taxonomy_releases VALUES (?, 1, 'Test',
          '00000000-0000-4000-8000-000000000002', now())
        """,
          release);
      jdbc.update(
          """
        INSERT INTO curriculum.taxonomy_release_nodes
          (release_id, node_id, node_type, subject_id, name, status, sort_order)
        VALUES (?, ?, 'SUBJECT', ?, 'Toán', 'ACTIVE', 0)
        """,
          release,
          node,
          node);
      for (String table : new String[] {"taxonomy_releases", "taxonomy_release_nodes"}) {
        String key = table.equals("taxonomy_releases") ? "id" : "release_id";
        for (String mutation :
            new String[] {
              "UPDATE curriculum." + table + " SET " + key + " = " + key,
              "DELETE FROM curriculum." + table
            }) {
          assertThatThrownBy(() -> jdbc.update(mutation + " WHERE " + key + " = ?", release))
              .isInstanceOf(DataAccessException.class)
              .hasMessageContaining("Published taxonomy is immutable");
        }
      }
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      """
          INSERT INTO curriculum.taxonomy_release_nodes
            (release_id, node_id, node_type, subject_id, name, status, sort_order)
          VALUES (?, ?, NULL, ?, 'Invalid', 'ACTIVE', 0)
          """,
                      release,
                      UUID.randomUUID(),
                      node))
          .isInstanceOf(DataAccessException.class)
          .hasMessageContaining("node_type");
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      """
          INSERT INTO curriculum.taxonomy_seed_entries VALUES
            ('test-invalid', 'INVALID', ?, 'Test', 'Test', 1, now())
          """,
                      node))
          .isInstanceOf(DataAccessException.class)
          .hasMessageContaining("node_type");
    }
  }

  @Test
  void upgradePreservesDataAndGrantsOnlyExistingActiveAdminsOnce() {
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      Flyway baseline =
          Flyway.configure()
              .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
              .target("202611020001")
              .load();
      baseline.migrate();
      JdbcTemplate upgrade =
          new JdbcTemplate(
              new DriverManagerDataSource(
                  postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
      UUID account = UUID.randomUUID();
      UUID workspace = UUID.randomUUID();
      upgrade.update(
          """
          INSERT INTO identity.accounts (id, email) VALUES (?, 'admin@example.test'),
            (gen_random_uuid(), 'teacher@example.test'), (gen_random_uuid(), 'suspended@example.test')
          """,
          account);
      upgrade.update(
          "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Test', 'PERSONAL')",
          workspace);
      upgrade.update(
          """
          INSERT INTO identity.memberships (id, account_id, workspace_id, role, status)
          SELECT gen_random_uuid(), id, ?,
            CASE WHEN email = 'teacher@example.test' THEN 'TEACHER' ELSE 'SYSTEM_ADMIN' END,
            CASE WHEN email = 'suspended@example.test' THEN 'SUSPENDED' ELSE 'ACTIVE' END
          FROM identity.accounts
          WHERE email IN ('admin@example.test', 'teacher@example.test', 'suspended@example.test')
          """,
          workspace);
      upgrade.update(
          """
          INSERT INTO curriculum.subjects (id, workspace_id, name, grade_level, status, created_by)
          VALUES (gen_random_uuid(), ?, 'Dữ liệu riêng', 'Lớp 12', 'ACTIVE', ?)
          """,
          workspace,
          account);
      // Scope this upgrade test to taxonomy so later unrelated migrations do not change its count.
      Flyway latest =
          Flyway.configure()
              .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
              .target("202611030001")
              .load();
      assertThat(latest.migrate().migrationsExecuted).isEqualTo(1);
      assertThat(latest.validateWithResult().validationSuccessful).isTrue();
      assertThat(latest.migrate().migrationsExecuted).isZero();
      assertThat(
              upgrade.queryForObject(
                  """
          SELECT count(*) FROM identity.memberships WHERE account_id = ? AND role = 'SYSTEM_ADMIN'
            AND workspace_id = '00000000-0000-4000-8000-000000000001' AND status = 'ACTIVE'
          """,
                  Integer.class,
                  account))
          .isEqualTo(1);
      assertThat(
              upgrade.queryForObject(
                  "SELECT count(*) FROM identity.memberships WHERE workspace_id = ?",
                  Integer.class,
                  workspace))
          .isEqualTo(3);
      assertThat(
              upgrade.queryForObject(
                  """
          SELECT count(*) FROM identity.memberships
          WHERE workspace_id = '00000000-0000-4000-8000-000000000001'
          """,
                  Integer.class))
          .isEqualTo(1);
      assertThat(
              upgrade.queryForObject(
                  "SELECT name FROM curriculum.subjects WHERE workspace_id = ?",
                  String.class,
                  workspace))
          .isEqualTo("Dữ liệu riêng");
    }
  }
}
