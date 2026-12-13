package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.RegradeStore;
import com.ems.teachmate.attempt.domain.model.Regrade;
import com.ems.teachmate.attempt.domain.model.Regrade.Change;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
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
class JdbcRegradeStore implements RegradeStore {
  private final JdbcTemplate jdbc;

  @Override
  public Optional<Regrade> find(
      UUID workspaceId, UUID assignmentId, UUID questionId, int toVersion) {
    return jdbc
        .query(
            """
        SELECT * FROM attempt.regrades
        WHERE workspace_id = ? AND assignment_id = ? AND question_id = ? AND to_version = ?
        """,
            this::row,
            workspaceId,
            assignmentId,
            questionId,
            toVersion)
        .stream()
        .findFirst();
  }

  @Override
  public boolean insert(UUID workspaceId, Regrade regrade) {
    return jdbc.update(
            """
        INSERT INTO attempt.regrades (
          workspace_id, id, assignment_id, publication_id, question_id, from_version, to_version,
          reason, actor_id, created_at, correlation_id, affected_count, changed_count)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT (workspace_id, assignment_id, question_id, to_version) DO NOTHING
        """,
            workspaceId,
            regrade.id(),
            regrade.assignmentId(),
            regrade.publicationId(),
            regrade.questionId(),
            regrade.fromVersion(),
            regrade.toVersion(),
            regrade.reason(),
            regrade.actorId(),
            regrade.createdAt().atOffset(ZoneOffset.UTC),
            regrade.correlationId(),
            regrade.affectedCount(),
            regrade.changedCount())
        == 1;
  }

  @Override
  public void insertChange(UUID workspaceId, Change change) {
    jdbc.update(
        """
        INSERT INTO attempt.regrade_changes (
          workspace_id, regrade_id, attempt_id, student_id, previous_score_version, score_version,
          old_score, new_score, old_status, new_status)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
        workspaceId,
        change.regradeId(),
        change.attemptId(),
        change.studentId(),
        change.previousScoreVersion(),
        change.scoreVersion(),
        change.oldScore(),
        change.newScore(),
        change.oldStatus().name(),
        change.newStatus().name());
  }

  @Override
  public List<Regrade> forAssignment(UUID workspaceId, UUID assignmentId) {
    return jdbc.query(
        """
        SELECT * FROM attempt.regrades WHERE workspace_id = ? AND assignment_id = ?
        ORDER BY created_at DESC, id DESC
        """,
        this::row,
        workspaceId,
        assignmentId);
  }

  @Override
  public List<Change> changesForAssignment(UUID workspaceId, UUID assignmentId) {
    return jdbc.query(
        """
        SELECT c.* FROM attempt.regrade_changes c
        JOIN attempt.regrades r ON r.workspace_id = c.workspace_id AND r.id = c.regrade_id
        WHERE c.workspace_id = ? AND r.assignment_id = ?
        ORDER BY c.attempt_id
        """,
        (rs, row) ->
            new Change(
                rs.getObject("regrade_id", UUID.class),
                rs.getObject("attempt_id", UUID.class),
                rs.getObject("student_id", UUID.class),
                rs.getInt("previous_score_version"),
                rs.getInt("score_version"),
                rs.getBigDecimal("old_score"),
                rs.getBigDecimal("new_score"),
                ScoringStatus.valueOf(rs.getString("old_status")),
                ScoringStatus.valueOf(rs.getString("new_status"))),
        workspaceId,
        assignmentId);
  }

  private Regrade row(ResultSet rs, int index) throws SQLException {
    return new Regrade(
        rs.getObject("id", UUID.class),
        rs.getObject("assignment_id", UUID.class),
        rs.getObject("publication_id", UUID.class),
        rs.getObject("question_id", UUID.class),
        rs.getInt("from_version"),
        rs.getInt("to_version"),
        rs.getString("reason"),
        rs.getObject("actor_id", UUID.class),
        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
        rs.getString("correlation_id"),
        rs.getInt("affected_count"),
        rs.getInt("changed_count"));
  }
}
