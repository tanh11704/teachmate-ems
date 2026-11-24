package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class QuestionConceptMigrationTests {
  private static final UUID PLATFORM = UUID.fromString("00000000-0000-4000-8000-000000000001");
  private static final UUID SYSTEM = UUID.fromString("00000000-0000-4000-8000-000000000002");
  private JdbcTemplate jdbc;

  @Test
  void mapsOnlyTagsNamingExactlyOneSelectableConceptAndKeepsTheRestAsLegacyTags() {
    try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")) {
      postgres.start();
      String url = postgres.getJdbcUrl();
      String user = postgres.getUsername();
      String password = postgres.getPassword();
      Flyway.configure().dataSource(url, user, password).target("202611050002").load().migrate();
      jdbc = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
      UUID author = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-hash')",
          author,
          "mapping-" + author + "@example.test");
      UUID own = workspace();
      UUID other = workspace();
      UUID ownLesson = lesson(own, author, "ACTIVE");
      UUID unique = concept(own, ownLesson, author, "Đạo hàm", "ACTIVE");
      concept(own, ownLesson, author, "Hàm số", "ACTIVE");
      concept(own, lesson(own, author, "ACTIVE"), author, "hàm số", "ACTIVE");
      concept(own, ownLesson, author, "Giới hạn", "ARCHIVED");
      concept(own, lesson(own, author, "ARCHIVED"), author, "Lượng giác", "ACTIVE");
      concept(other, lesson(other, author, "ACTIVE"), author, "Tích phân", "ACTIVE");
      UUID platformLesson = lesson(PLATFORM, SYSTEM, "ACTIVE");
      UUID published = concept(PLATFORM, platformLesson, SYSTEM, "Nguyên hàm", "ACTIVE");
      UUID hidden = concept(PLATFORM, platformLesson, SYSTEM, "Số phức", "ACTIVE");
      concept(PLATFORM, platformLesson, SYSTEM, "Xác suất", "ACTIVE");
      publish(1, published, "Nguyên hàm", "ACTIVE", hidden, "Số phức", "ACTIVE");
      publish(2, published, "Nguyên hàm", "ACTIVE", hidden, "Số phức", "ARCHIVED");
      UUID question = UUID.randomUUID();
      jdbc.update(
          """
          INSERT INTO questionbank.questions (id, workspace_id, author_id, content, question_type,
            grading_guide, subject, expected_time_seconds, cognitive_level, lifecycle, visibility,
            version, created_at, updated_at)
          VALUES (?, ?, ?, 'Nội dung', 'ESSAY', 'Hướng dẫn', 'Toán', 60, 'VAN_DUNG', 'READY',
            'PRIVATE', 1, now(), now())
          """,
          question,
          own,
          author);
      for (String tag :
          new String[] {
            " đạo HÀM ",
            "Đạo hàm",
            "Hàm số",
            "Giới hạn",
            "Lượng giác",
            "Tích phân",
            "Nguyên hàm",
            "Số phức",
            "Xác suất",
            "Tự do"
          })
        jdbc.update(
            "INSERT INTO questionbank.question_concepts (question_id, concept) VALUES (?, ?)",
            question,
            tag);

      Flyway upgrade = Flyway.configure().dataSource(url, user, password).load();
      assertThat(upgrade.migrate().migrationsExecuted).isPositive();
      assertThat(upgrade.validateWithResult().validationSuccessful).isTrue();

      assertThat(
              jdbc.queryForList(
                  """
                  SELECT concept_id FROM questionbank.question_concept_mappings
                  WHERE question_id = ? AND NOT is_primary
                  """,
                  UUID.class,
                  question))
          .containsExactlyInAnyOrder(unique, published);
      assertThat(
              jdbc.queryForList(
                  "SELECT concept FROM questionbank.question_concepts WHERE question_id = ?",
                  String.class,
                  question))
          .containsExactlyInAnyOrder(
              "Hàm số", "Giới hạn", "Lượng giác", "Tích phân", "Số phức", "Xác suất", "Tự do");
    }
  }

  private UUID workspace() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Mapping', 'PERSONAL')",
        id);
    return id;
  }

  private UUID lesson(UUID workspace, UUID actor, String subjectStatus) {
    UUID subject = UUID.randomUUID();
    UUID chapter = UUID.randomUUID();
    UUID lesson = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO curriculum.subjects (id, workspace_id, name, grade_level, status, created_by)
        VALUES (?, ?, ?, '12', ?, ?)
        """,
        subject,
        workspace,
        "Môn " + subject,
        subjectStatus,
        actor);
    jdbc.update(
        """
        INSERT INTO curriculum.topics
          (id, workspace_id, subject_id, parent_id, kind, name, sort_order, created_by)
        VALUES (?, ?, ?, NULL, 'CHAPTER', 'Chương', 0, ?), (?, ?, ?, ?, 'LESSON', 'Bài', 0, ?)
        """,
        chapter,
        workspace,
        subject,
        actor,
        lesson,
        workspace,
        subject,
        chapter,
        actor);
    return lesson;
  }

  private UUID concept(UUID workspace, UUID lesson, UUID actor, String name, String status) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO curriculum.concepts
          (id, workspace_id, subject_id, topic_id, name, sort_order, status, created_by)
        SELECT ?, ?, subject_id, id, ?, 0, ?, ? FROM curriculum.topics WHERE id = ?
        """,
        id,
        workspace,
        name,
        status,
        actor,
        lesson);
    return id;
  }

  private void publish(
      int version,
      UUID first,
      String firstName,
      String firstStatus,
      UUID second,
      String secondName,
      String secondStatus) {
    UUID release = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_releases (id, version, note, published_by, published_at)
        VALUES (?, ?, 'Test', ?, now())
        """,
        release,
        version,
        SYSTEM);
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_release_nodes
          (release_id, node_id, node_type, subject_id, parent_id, name, status, sort_order)
        VALUES (?, ?, 'CONCEPT', ?, ?, ?, ?, 0), (?, ?, 'CONCEPT', ?, ?, ?, ?, 1)
        """,
        release,
        first,
        release,
        release,
        firstName,
        firstStatus,
        release,
        second,
        release,
        release,
        secondName,
        secondStatus);
  }
}
