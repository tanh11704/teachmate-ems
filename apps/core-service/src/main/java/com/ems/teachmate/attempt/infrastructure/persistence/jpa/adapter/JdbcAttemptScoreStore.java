package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import java.math.BigDecimal;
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
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
class JdbcAttemptScoreStore implements AttemptScoreStore {
  private static final TypeReference<Map<String, Boolean>> STATEMENTS = new TypeReference<>() {};

  private final NamedParameterJdbcTemplate jdbc;
  private final ObjectMapper json;

  @Override
  public List<ScoredRef> scoredAfter(ScoredRef after, int limit) {
    MapSqlParameterSource parameters = new MapSqlParameterSource("limit", limit);
    String cursor = "";
    if (after != null) {
      cursor =
          """
          WHERE (scored_at, attempt_id, score_version, workspace_id)
              > (:after, :attempt, :version, :workspace)
          """;
      parameters
          .addValue("after", after.scoredAt().atOffset(ZoneOffset.UTC))
          .addValue("attempt", after.attemptId())
          .addValue("version", after.scoreVersion())
          .addValue("workspace", after.workspaceId());
    }
    return jdbc.query(
        """
        SELECT workspace_id, attempt_id, score_version, scored_at
        FROM attempt.attempt_scores
        """
            + cursor
            + """
        ORDER BY scored_at, attempt_id, score_version, workspace_id LIMIT :limit
        """,
        parameters,
        (rs, row) ->
            new ScoredRef(
                rs.getObject("workspace_id", UUID.class), rs.getObject("attempt_id", UUID.class),
                rs.getInt("score_version"),
                    rs.getObject("scored_at", OffsetDateTime.class).toInstant()));
  }

  @Override
  public Optional<AttemptScore> latest(UUID workspaceId, UUID attemptId) {
    Map<String, UUID> scope = Map.of("workspace", workspaceId, "attempt", attemptId);
    return jdbc
        .query(
            """
        SELECT score_version, ruleset, status, auto_score, max_score, scored_at, graded_at
        FROM attempt.attempt_scores
        WHERE workspace_id = :workspace AND attempt_id = :attempt
        ORDER BY score_version DESC LIMIT 1
        """,
            scope,
            (rs, row) ->
                new Header(
                    rs.getInt("score_version"),
                    rs.getString("ruleset"),
                    scoringStatus(rs),
                    rs.getBigDecimal("auto_score"),
                    rs.getBigDecimal("max_score"),
                    instant(rs, "scored_at"),
                    instant(rs, "graded_at")))
        .stream()
        .findFirst()
        .map(
            header ->
                new AttemptScore(
                    attemptId,
                    header.version(),
                    header.ruleset(),
                    header.status(),
                    header.autoScore(),
                    header.maxScore(),
                    header.scoredAt(),
                    header.gradedAt(),
                    items(new MapSqlParameterSource(scope).addValue("version", header.version()))));
  }

  private List<ItemResult> items(SqlParameterSource params) {
    return jdbc.query(
        """
        SELECT position, question_id, question_version, question_type, raw_answer,
               normalized_answer, outcome, score, max_score, COALESCE(key_version, question_version) AS key_version
        FROM attempt.attempt_item_results
        WHERE workspace_id = :workspace AND attempt_id = :attempt AND score_version = :version
        ORDER BY position
        """,
        params,
        (rs, row) -> {
          String raw = rs.getString("raw_answer");
          return new ItemResult(
              rs.getInt("position"),
              rs.getObject("question_id", UUID.class),
              rs.getInt("question_version"),
              QuestionType.valueOf(rs.getString("question_type")),
              raw == null ? null : JdbcAttemptAnswerStore.readAnswer(json, json.readTree(raw)),
              rs.getString("normalized_answer"),
              ItemOutcome.valueOf(rs.getString("outcome")),
              rs.getBigDecimal("score"),
              rs.getBigDecimal("max_score"),
              rs.getInt("key_version"));
        });
  }

  @Override
  public boolean insertIfAbsent(Attempt attempt, AttemptScore score) {
    return insert(attempt, score, true);
  }

  @Override
  public void insertNextVersion(Attempt attempt, AttemptScore score) {
    insert(attempt, score, false);
  }

  private boolean insert(Attempt attempt, AttemptScore score, boolean ignoreDuplicate) {
    Map<String, Object> version =
        Map.of(
            "workspace",
            attempt.workspaceId(),
            "attempt",
            attempt.id(),
            "version",
            score.scoreVersion());
    int inserted =
        jdbc.update(
            """
        INSERT INTO attempt.attempt_scores (
            workspace_id, attempt_id, score_version, ruleset, status, auto_score, max_score, scored_at, graded_at
        ) VALUES (:workspace, :attempt, :version, :ruleset, :status, :autoScore, :maxScore, :scoredAt, :gradedAt)
        """
                + (ignoreDuplicate
                    ? "ON CONFLICT (workspace_id, attempt_id, score_version) DO NOTHING"
                    : ""),
            new MapSqlParameterSource(version)
                .addValue("ruleset", score.ruleset())
                .addValue("status", score.status().name())
                .addValue("autoScore", score.autoScore())
                .addValue("maxScore", score.maxScore())
                .addValue("scoredAt", score.scoredAt().atOffset(ZoneOffset.UTC))
                .addValue(
                    "gradedAt",
                    score.gradedAt() == null ? null : score.gradedAt().atOffset(ZoneOffset.UTC)));
    if (inserted == 0) return false;
    SqlParameterSource[] batch =
        score.items().stream()
            .map(
                item ->
                    new MapSqlParameterSource(version)
                        .addValue("question", item.questionId())
                        .addValue("questionVersion", item.questionVersion())
                        .addValue(
                            "keyVersion",
                            item.keyVersion() == item.questionVersion() ? null : item.keyVersion())
                        .addValue("position", item.position())
                        .addValue("type", item.type().name())
                        .addValue(
                            "raw",
                            item.rawAnswer() == null
                                ? null
                                : json.writeValueAsString(item.rawAnswer()))
                        .addValue("normalized", item.normalizedAnswer())
                        .addValue("outcome", item.outcome().name())
                        .addValue("score", item.score())
                        .addValue("max", item.maxScore()))
            .toArray(SqlParameterSource[]::new);
    jdbc.batchUpdate(
        """
        INSERT INTO attempt.attempt_item_results (
            workspace_id, attempt_id, score_version, question_id, question_version, key_version, position,
            question_type, raw_answer, normalized_answer, outcome, score, max_score
        ) VALUES (:workspace, :attempt, :version, :question, :questionVersion, :keyVersion, :position,
            :type, CAST(:raw AS jsonb), :normalized, :outcome, :score, :max)
        """,
        batch);
    return true;
  }

  @Override
  public List<SubmittedAttemptRow> submittedForAssignment(UUID workspaceId, UUID assignmentId) {
    return jdbc.query(
        """
        SELECT a.id, a.student_id, a.attempt_number, r.submitted_at, s.status, s.auto_score, s.max_score
        FROM attempt.attempts a
        JOIN attempt.submission_receipts r ON r.workspace_id = a.workspace_id AND r.attempt_id = a.id
        LEFT JOIN LATERAL (
            SELECT status, auto_score, max_score FROM attempt.attempt_scores
            WHERE workspace_id = a.workspace_id AND attempt_id = a.id
            ORDER BY score_version DESC LIMIT 1
        ) s ON TRUE
        WHERE a.workspace_id = :workspace AND a.assignment_id = :assignment AND a.status = 'SUBMITTED'
        ORDER BY r.submitted_at DESC, a.id
        """,
        Map.of("workspace", workspaceId, "assignment", assignmentId),
        (rs, row) ->
            new SubmittedAttemptRow(
                rs.getObject("id", UUID.class),
                rs.getObject("student_id", UUID.class),
                rs.getInt("attempt_number"),
                instant(rs, "submitted_at"),
                scoringStatus(rs),
                rs.getBigDecimal("auto_score"),
                rs.getBigDecimal("max_score")));
  }

  @Override
  public List<PublicationItemRow> latestItemResultsForPublication(
      UUID workspaceId, UUID assessmentId, UUID publicationId) {
    return jdbc.query(
        """
        SELECT a.id AS attempt_id, a.student_id, r.question_id, r.question_version, r.question_type,
               CASE WHEN r.question_type = 'MULTIPLE_CHOICE' THEN r.raw_answer->>'selectedKey' END AS selected_key,
               (CASE WHEN r.question_type = 'TRUE_FALSE' THEN r.raw_answer->'statements' END)::text AS statements,
               r.outcome, r.score, r.max_score, s.score_version, s.scored_at
        FROM attempt.attempts a
        JOIN LATERAL (
            SELECT score_version, scored_at FROM attempt.attempt_scores
            WHERE workspace_id = a.workspace_id AND attempt_id = a.id
            ORDER BY score_version DESC LIMIT 1
        ) s ON TRUE
        JOIN attempt.attempt_item_results r ON r.workspace_id = a.workspace_id
            AND r.attempt_id = a.id AND r.score_version = s.score_version
        WHERE a.workspace_id = :workspace AND a.assessment_id = :assessment
            AND a.publication_id = :publication AND a.status = 'SUBMITTED'
        ORDER BY a.id, r.position
        """,
        Map.of("workspace", workspaceId, "assessment", assessmentId, "publication", publicationId),
        (rs, row) ->
            new PublicationItemRow(
                rs.getObject("attempt_id", UUID.class),
                rs.getObject("student_id", UUID.class),
                rs.getObject("question_id", UUID.class),
                rs.getInt("question_version"),
                QuestionType.valueOf(rs.getString("question_type")),
                rs.getString("selected_key"),
                readStatements(rs.getString("statements")),
                ItemOutcome.valueOf(rs.getString("outcome")),
                rs.getBigDecimal("score"),
                rs.getBigDecimal("max_score"),
                rs.getInt("score_version"),
                instant(rs, "scored_at")));
  }

  private Map<String, Boolean> readStatements(String stored) {
    Map<String, Boolean> statements = stored == null ? null : json.readValue(stored, STATEMENTS);
    if (statements == null) return Map.of();
    statements.values().removeIf(value -> value == null);
    return statements;
  }

  private static ScoringStatus scoringStatus(ResultSet rs) throws SQLException {
    String status = rs.getString("status");
    return status == null ? null : ScoringStatus.valueOf(status);
  }

  private static Instant instant(ResultSet rs, String name) throws SQLException {
    OffsetDateTime instant = rs.getObject(name, OffsetDateTime.class);
    return instant == null ? null : instant.toInstant();
  }

  private record Header(
      int version,
      String ruleset,
      ScoringStatus status,
      BigDecimal autoScore,
      BigDecimal maxScore,
      Instant scoredAt,
      Instant gradedAt) {}
}
