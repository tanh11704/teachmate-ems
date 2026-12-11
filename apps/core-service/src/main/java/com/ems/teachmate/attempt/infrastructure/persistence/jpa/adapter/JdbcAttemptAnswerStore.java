package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.AttemptAnswerStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ChoiceAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.ShortTextAnswer;
import com.ems.teachmate.attempt.domain.model.AnswerValue.TrueFalseAnswer;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
public class JdbcAttemptAnswerStore implements AttemptAnswerStore {
  private final NamedParameterJdbcTemplate jdbc;
  private final ObjectMapper json;

  @Override
  public AttemptAnswer upsert(Attempt attempt, UUID questionId, AnswerValue answer, Instant now) {
    try {
      return jdbc
          .query(
              """
              INSERT INTO attempt.attempt_answers AS previous (
                workspace_id, attempt_id, question_id, answer, updated_at
              )
              SELECT a.workspace_id, a.id, :question, CAST(:answer AS jsonb), :now
              FROM attempt.attempts a
              WHERE a.workspace_id = :workspace AND a.id = :id AND a.student_id = :student
              ON CONFLICT (workspace_id, attempt_id, question_id)
              DO UPDATE SET answer = EXCLUDED.answer, version = previous.version + 1,
                updated_at = EXCLUDED.updated_at
              RETURNING question_id, answer, version, updated_at
              """,
              new MapSqlParameterSource(owner(attempt))
                  .addValue("question", questionId)
                  .addValue("answer", answer == null ? null : json.writeValueAsString(answer))
                  .addValue("now", now.atOffset(ZoneOffset.UTC)),
              this::mapAnswer)
          .stream()
          .findFirst()
          .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_NOT_FOUND));
    } catch (DataIntegrityViolationException failure) {
      if (failure.getMostSpecificCause() instanceof SQLException sql
          && "23503".equals(sql.getSQLState())) {
        throw new AttemptException(AttemptError.ATTEMPT_ITEM_NOT_FOUND, failure);
      }
      throw failure;
    }
  }

  @Override
  public List<AttemptAnswer> findAll(Attempt attempt) {
    return jdbc.query(
        """
        SELECT r.question_id, r.answer, r.version, r.updated_at
        FROM attempt.attempt_answers r
        JOIN attempt.attempts a ON a.workspace_id = r.workspace_id AND a.id = r.attempt_id
        WHERE r.workspace_id = :workspace AND r.attempt_id = :id AND a.student_id = :student
        """,
        owner(attempt),
        this::mapAnswer);
  }

  private AttemptAnswer mapAnswer(ResultSet rs, int row) throws SQLException {
    String stored = rs.getString("answer");
    return new AttemptAnswer(
        rs.getObject("question_id", UUID.class),
        stored == null ? null : readAnswer(json.readTree(stored)),
        rs.getInt("version"),
        rs.getObject("updated_at", OffsetDateTime.class).toInstant());
  }

  private AnswerValue readAnswer(JsonNode stored) {
    if (stored.has("selectedKey")) return json.treeToValue(stored, ChoiceAnswer.class);
    if (stored.has("statements")) return json.treeToValue(stored, TrueFalseAnswer.class);
    return json.treeToValue(stored, ShortTextAnswer.class);
  }

  private Map<String, UUID> owner(Attempt attempt) {
    return Map.of(
        "workspace", attempt.workspaceId(), "id", attempt.id(), "student", attempt.studentId());
  }
}
