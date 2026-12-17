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
import java.util.Optional;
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
  public Optional<AttemptAnswer> writeIfVersion(
      Attempt attempt, UUID questionId, int expectedVersion, AnswerValue answer, Instant now) {
    try {
      return jdbc
          .query(
              expectedVersion == 0
                  ? """
              INSERT INTO attempt.attempt_answers (
                workspace_id, attempt_id, question_id, answer, updated_at
              )
              SELECT a.workspace_id, a.id, :question, CAST(:answer AS jsonb), :now
              FROM attempt.attempts a
              WHERE a.workspace_id = :workspace AND a.id = :id AND a.student_id = :student
              ON CONFLICT (workspace_id, attempt_id, question_id) DO NOTHING
              RETURNING question_id, answer, version, updated_at
              """
                  : """
              UPDATE attempt.attempt_answers r
              SET answer = CAST(:answer AS jsonb), version = r.version + 1, updated_at = :now
              FROM attempt.attempts a
              WHERE r.workspace_id = :workspace AND r.attempt_id = :id AND r.question_id = :question
                AND r.version = :expected AND a.workspace_id = r.workspace_id
                AND a.id = r.attempt_id AND a.student_id = :student
              RETURNING r.question_id, r.answer, r.version, r.updated_at
              """,
              new MapSqlParameterSource(owner(attempt))
                  .addValue("question", questionId)
                  .addValue("expected", expectedVersion)
                  .addValue("answer", answer == null ? null : json.writeValueAsString(answer))
                  .addValue("now", now.atOffset(ZoneOffset.UTC)),
              this::mapAnswer)
          .stream()
          .findFirst();
    } catch (DataIntegrityViolationException failure) {
      if (failure.getMostSpecificCause() instanceof SQLException sql
          && "23503".equals(sql.getSQLState())) {
        throw new AttemptException(AttemptError.ATTEMPT_ITEM_NOT_FOUND, failure);
      }
      throw failure;
    }
  }

  @Override
  public Optional<AttemptAnswer> find(Attempt attempt, UUID questionId) {
    return jdbc
        .query(
            """
        SELECT r.question_id, r.answer, r.version, r.updated_at
        FROM attempt.attempt_answers r
        JOIN attempt.attempts a ON a.workspace_id = r.workspace_id AND a.id = r.attempt_id
        WHERE r.workspace_id = :workspace AND r.attempt_id = :id AND r.question_id = :question
          AND a.student_id = :student
        """,
            new MapSqlParameterSource(owner(attempt)).addValue("question", questionId),
            this::mapAnswer)
        .stream()
        .findFirst();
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
        stored == null ? null : readAnswer(json, json.readTree(stored)),
        rs.getInt("version"),
        rs.getObject("updated_at", OffsetDateTime.class).toInstant());
  }

  static AnswerValue readAnswer(ObjectMapper json, JsonNode stored) {
    if (stored.has("selectedKey")) return json.treeToValue(stored, ChoiceAnswer.class);
    if (stored.has("statements")) return json.treeToValue(stored, TrueFalseAnswer.class);
    return json.treeToValue(stored, ShortTextAnswer.class);
  }

  private Map<String, UUID> owner(Attempt attempt) {
    return Map.of(
        "workspace", attempt.workspaceId(), "id", attempt.id(), "student", attempt.studentId());
  }
}
