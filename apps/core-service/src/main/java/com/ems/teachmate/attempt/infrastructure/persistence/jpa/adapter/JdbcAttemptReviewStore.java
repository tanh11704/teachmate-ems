package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.AttemptReviewStore;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcAttemptReviewStore implements AttemptReviewStore {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public AttemptReview find(Attempt attempt) {
    return jdbc.queryForObject(
        """
        SELECT EXISTS (
          SELECT 1 FROM attempt.attempt_open_reviews
          WHERE workspace_id = :workspace AND attempt_id = :id
        ) AS review_open,
        ARRAY(
          SELECT question_id FROM attempt.attempt_question_flags
          WHERE workspace_id = :workspace AND attempt_id = :id
          ORDER BY question_id
        ) AS flags
        """,
        scope(attempt),
        (row, index) ->
            new AttemptReview(
                row.getBoolean("review_open"),
                Arrays.asList((UUID[]) row.getArray("flags").getArray())));
  }

  @Override
  public boolean lockInProgress(Attempt attempt) {
    return !jdbc.queryForList(
            """
        SELECT id FROM attempt.attempts
        WHERE workspace_id = :workspace AND id = :id AND student_id = :student
          AND status = 'IN_PROGRESS'
        FOR UPDATE
        """,
            new MapSqlParameterSource(scope(attempt)).addValue("student", attempt.studentId()),
            UUID.class)
        .isEmpty();
  }

  @Override
  public void setOpen(Attempt attempt, boolean open) {
    jdbc.update(
        open
            ? """
          INSERT INTO attempt.attempt_open_reviews (workspace_id, attempt_id)
          VALUES (:workspace, :id) ON CONFLICT DO NOTHING
          """
            : """
          DELETE FROM attempt.attempt_open_reviews
          WHERE workspace_id = :workspace AND attempt_id = :id
          """,
        scope(attempt));
  }

  @Override
  public void setFlag(Attempt attempt, UUID questionId, boolean flagged) {
    jdbc.update(
        flagged
            ? """
          INSERT INTO attempt.attempt_question_flags (workspace_id, attempt_id, question_id)
          VALUES (:workspace, :id, :question) ON CONFLICT DO NOTHING
          """
            : """
          DELETE FROM attempt.attempt_question_flags
          WHERE workspace_id = :workspace AND attempt_id = :id AND question_id = :question
          """,
        new MapSqlParameterSource(scope(attempt)).addValue("question", questionId));
  }

  private Map<String, UUID> scope(Attempt attempt) {
    return Map.of("workspace", attempt.workspaceId(), "id", attempt.id());
  }
}
