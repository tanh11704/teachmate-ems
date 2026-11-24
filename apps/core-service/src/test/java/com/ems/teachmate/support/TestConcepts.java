package com.ems.teachmate.support;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Real curriculum fixtures shared by question-bank and assessment HTTP tests. */
public final class TestConcepts {
  private TestConcepts() {}

  public static UUID concept(JdbcTemplate jdbc, UUID workspace, String name, String status) {
    UUID author =
        jdbc.queryForObject(
            "SELECT account_id FROM identity.memberships WHERE workspace_id = ? LIMIT 1",
            UUID.class,
            workspace);
    UUID subject = UUID.randomUUID();
    UUID chapter = UUID.randomUUID();
    UUID lesson = UUID.randomUUID();
    UUID concept = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO curriculum.subjects (id, workspace_id, name, grade_level, status, created_by)
        VALUES (?, ?, ?, '12', 'ACTIVE', ?)
        """,
        subject,
        workspace,
        "Toán " + subject,
        author);
    jdbc.update(
        """
        INSERT INTO curriculum.topics
          (id, workspace_id, subject_id, parent_id, kind, name, sort_order, created_by)
        VALUES (?, ?, ?, NULL, 'CHAPTER', 'Chương', 0, ?), (?, ?, ?, ?, 'LESSON', 'Bài', 0, ?)
        """,
        chapter,
        workspace,
        subject,
        author,
        lesson,
        workspace,
        subject,
        chapter,
        author);
    jdbc.update(
        """
        INSERT INTO curriculum.concepts
          (id, workspace_id, subject_id, topic_id, name, sort_order, status, created_by)
        VALUES (?, ?, ?, ?, ?, 0, ?, ?)
        """,
        concept,
        workspace,
        subject,
        lesson,
        name,
        status,
        author);
    return concept;
  }
}
