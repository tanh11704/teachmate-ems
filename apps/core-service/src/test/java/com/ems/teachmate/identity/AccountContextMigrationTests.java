package com.ems.teachmate.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

class AccountContextMigrationTests {
  @Test
  void reclassifiesLegacyContextsWithoutMovingOrDeletingData() {
    try (PostgreSQLContainer postgres =
        new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))) {
      postgres.start();
      DriverManagerDataSource source =
          new DriverManagerDataSource(
              postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
      Flyway.configure()
          .dataSource(source)
          .locations("classpath:db/migration")
          .target("202610180004")
          .load()
          .migrate();
      JdbcTemplate jdbc = new JdbcTemplate(source);
      UUID student = account(jdbc);
      UUID parent = account(jdbc);
      UUID teacher = account(jdbc);
      UUID studentWorkspace = workspace(jdbc, student, "STUDENT");
      UUID parentWorkspace = workspace(jdbc, parent, "PARENT");
      UUID teacherWorkspace = workspace(jdbc, teacher, "TEACHER");
      UUID mixedWorkspace = workspace(jdbc, student, "STUDENT");
      membership(jdbc, teacher, mixedWorkspace, "TEACHER", "LEFT");
      jdbc.update(
          "UPDATE identity.memberships SET status = 'SUSPENDED' WHERE workspace_id = ?",
          parentWorkspace);
      UUID classroom = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO classroom.classrooms (id, workspace_id, created_by, name, subject, join_code, status) VALUES (?, ?, ?, 'Legacy class', 'Math', 'ABCD2345', 'ACTIVE')",
          classroom,
          teacherWorkspace,
          teacher);
      UUID enrollment = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO classroom.enrollments (id, workspace_id, classroom_id, student_id, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
          enrollment,
          teacherWorkspace,
          classroom,
          student);
      jdbc.update(
          "INSERT INTO identity.account_permission_overrides (account_id, workspace_id, permission_code, effect) VALUES (?, ?, 'CLASSROOM_JOIN', 'GRANT')",
          student,
          studentWorkspace);
      UUID curriculumWorkspace = workspace(jdbc, student, "STUDENT");
      jdbc.update(
          "INSERT INTO curriculum.subjects (id, workspace_id, name, grade_level, status, created_by) VALUES (?, ?, 'Legacy curriculum', '10', 'ACTIVE', ?)",
          UUID.randomUUID(),
          curriculumWorkspace,
          student);
      int memberships = count(jdbc, "identity.memberships");
      int overrides = count(jdbc, "identity.account_permission_overrides");
      int enrollments = count(jdbc, "classroom.enrollments");

      Flyway.configure().dataSource(source).locations("classpath:db/migration").load().migrate();

      assertWorkspace(
          jdbc,
          UUID.fromString("00000000-0000-4000-8000-000000000001"),
          "PLATFORM",
          "Nền tảng TeachMate");
      assertWorkspace(jdbc, studentWorkspace, "ACCOUNT", "Hồ sơ học sinh");
      assertWorkspace(jdbc, parentWorkspace, "ACCOUNT", "Hồ sơ phụ huynh");
      assertWorkspace(jdbc, teacherWorkspace, "PERSONAL", "Không gian cá nhân");
      assertWorkspace(jdbc, mixedWorkspace, "PERSONAL", "Không gian cá nhân");
      assertWorkspace(jdbc, curriculumWorkspace, "PERSONAL", "Không gian cá nhân");
      assertThat(count(jdbc, "identity.memberships")).isEqualTo(memberships);
      assertThat(count(jdbc, "identity.account_permission_overrides")).isEqualTo(overrides);
      assertThat(count(jdbc, "classroom.enrollments")).isEqualTo(enrollments);
      assertThat(
              jdbc.queryForObject(
                  "SELECT student_id FROM classroom.enrollments WHERE id = ? AND workspace_id = ? AND classroom_id = ?",
                  UUID.class,
                  enrollment,
                  teacherWorkspace,
                  classroom))
          .isEqualTo(student);
      assertThat(
              jdbc.queryForObject(
                  "SELECT effect FROM identity.account_permission_overrides WHERE account_id = ? AND workspace_id = ? AND permission_code = 'CLASSROOM_JOIN'",
                  String.class,
                  student,
                  studentWorkspace))
          .isEqualTo("GRANT");
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Invalid', 'BOGUS')",
                      UUID.randomUUID()))
          .hasMessageContaining("ck_workspaces_type");
    }
  }

  private UUID account(JdbcTemplate jdbc) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-fixture-hash')",
        id,
        id + "@example.test");
    return id;
  }

  private UUID workspace(JdbcTemplate jdbc, UUID account, String role) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Không gian cá nhân', 'PERSONAL')",
        id);
    membership(jdbc, account, id, role, "ACTIVE");
    return id;
  }

  private void membership(
      JdbcTemplate jdbc, UUID account, UUID workspace, String role, String status) {
    jdbc.update(
        "INSERT INTO identity.memberships (id, account_id, workspace_id, role, status) VALUES (?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        account,
        workspace,
        role,
        status);
  }

  private int count(JdbcTemplate jdbc, String table) {
    return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
  }

  private void assertWorkspace(JdbcTemplate jdbc, UUID id, String type, String name) {
    assertThat(jdbc.queryForMap("SELECT type, name FROM organization.workspaces WHERE id = ?", id))
        .containsEntry("type", type)
        .containsEntry("name", name);
  }
}
