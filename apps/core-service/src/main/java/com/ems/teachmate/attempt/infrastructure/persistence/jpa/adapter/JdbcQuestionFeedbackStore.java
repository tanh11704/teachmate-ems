package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.QuestionFeedbackStore;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback.Category;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback.Status;
import com.ems.teachmate.attempt.domain.model.Regrade;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcQuestionFeedbackStore implements QuestionFeedbackStore {
  private static final String SELECT =
      """
      SELECT f.*, i.position
      FROM attempt.question_feedback f
      JOIN attempt.attempt_items i USING (workspace_id, attempt_id, question_id)
      """;
  private final JdbcTemplate jdbc;

  @Override
  public boolean insert(UUID workspaceId, QuestionFeedback feedback) {
    return jdbc.update(
            """
        INSERT INTO attempt.question_feedback
          (workspace_id, id, attempt_id, question_id, student_id, category, comment, status, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, 'OPEN', ?)
        ON CONFLICT (workspace_id, attempt_id, question_id) DO NOTHING
        """,
            workspaceId,
            feedback.id(),
            feedback.attemptId(),
            feedback.questionId(),
            feedback.studentId(),
            feedback.category().name(),
            feedback.comment(),
            feedback.createdAt().atOffset(ZoneOffset.UTC))
        == 1;
  }

  @Override
  public List<QuestionFeedback> forAttempt(Attempt attempt) {
    return jdbc.query(
        SELECT
            + " WHERE f.workspace_id = ? AND f.attempt_id = ? AND f.student_id = ? ORDER BY i.position",
        this::row,
        attempt.workspaceId(),
        attempt.id(),
        attempt.studentId());
  }

  @Override
  public Optional<QuestionFeedback> find(Attempt attempt, UUID questionId) {
    return jdbc
        .query(
            SELECT
                + " WHERE f.workspace_id = ? AND f.attempt_id = ? AND f.student_id = ? AND f.question_id = ?",
            this::row,
            attempt.workspaceId(),
            attempt.id(),
            attempt.studentId(),
            questionId)
        .stream()
        .findFirst();
  }

  @Override
  public List<QuestionFeedback> forAssignment(UUID workspaceId, UUID assignmentId) {
    return jdbc.query(
        SELECT
            + """
        JOIN attempt.attempts a ON a.workspace_id = f.workspace_id AND a.id = f.attempt_id
        WHERE f.workspace_id = ? AND a.assignment_id = ?
        ORDER BY i.position, f.created_at DESC, f.id
        """,
        this::row,
        workspaceId,
        assignmentId);
  }

  @Override
  public Optional<QuestionFeedback> findForAssignment(
      UUID workspaceId, UUID assignmentId, UUID feedbackId) {
    return jdbc
        .query(
            SELECT
                + """
        JOIN attempt.attempts a ON a.workspace_id = f.workspace_id AND a.id = f.attempt_id
        WHERE f.workspace_id = ? AND a.assignment_id = ? AND f.id = ?
        """,
            this::row,
            workspaceId,
            assignmentId,
            feedbackId)
        .stream()
        .findFirst();
  }

  @Override
  public boolean dismiss(
      UUID workspaceId, UUID assignmentId, UUID feedbackId, UUID actor, Instant now, String note) {
    return jdbc.update(
            """
        UPDATE attempt.question_feedback f
        SET status = 'DISMISSED', closed_at = ?, closed_by = ?, close_note = ?
        FROM attempt.attempts a
        WHERE f.workspace_id = ? AND f.id = ? AND f.status = 'OPEN'
          AND a.workspace_id = f.workspace_id AND a.id = f.attempt_id AND a.assignment_id = ?
        """,
            now.atOffset(ZoneOffset.UTC),
            actor,
            note,
            workspaceId,
            feedbackId,
            assignmentId)
        == 1;
  }

  @Override
  public void resolve(UUID workspaceId, Regrade regrade) {
    jdbc.update(
        """
        UPDATE attempt.question_feedback f
        SET status = 'RESOLVED', closed_at = ?, closed_by = ?, regrade_id = ?
        FROM attempt.attempts a
        WHERE f.workspace_id = ? AND f.question_id = ? AND f.status = 'OPEN'
          AND a.workspace_id = f.workspace_id AND a.id = f.attempt_id AND a.assignment_id = ?
        """,
        regrade.createdAt().atOffset(ZoneOffset.UTC),
        regrade.actorId(),
        regrade.id(),
        workspaceId,
        regrade.questionId(),
        regrade.assignmentId());
  }

  private QuestionFeedback row(ResultSet rs, int index) throws SQLException {
    OffsetDateTime closedAt = rs.getObject("closed_at", OffsetDateTime.class);
    return new QuestionFeedback(
        rs.getObject("id", UUID.class),
        rs.getObject("attempt_id", UUID.class),
        rs.getObject("question_id", UUID.class),
        rs.getObject("student_id", UUID.class),
        rs.getInt("position"),
        Category.valueOf(rs.getString("category")),
        rs.getString("comment"),
        Status.valueOf(rs.getString("status")),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        closedAt == null ? null : closedAt.toInstant(),
        rs.getObject("closed_by", UUID.class),
        rs.getString("close_note"),
        rs.getObject("regrade_id", UUID.class));
  }
}
