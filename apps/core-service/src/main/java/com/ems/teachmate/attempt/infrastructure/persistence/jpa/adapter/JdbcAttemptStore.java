package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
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
public class JdbcAttemptStore implements AttemptStore {
  private static final TypeReference<List<String>> ANSWER_KEYS = new TypeReference<>() {};

  private final NamedParameterJdbcTemplate jdbc;
  private final ObjectMapper json;

  @Override
  public void lockSlot(UUID workspaceId, UUID assignmentId, UUID studentId) {
    jdbc.query(
        """
        SELECT pg_advisory_xact_lock(hashtextextended(
            CAST(:workspace AS text) || ':' || CAST(:assignment AS text) || ':' || CAST(:student AS text), 0))
        """,
        slot(workspaceId, assignmentId, studentId),
        rs -> {});
  }

  @Override
  public Optional<Attempt> findInProgress(UUID workspaceId, UUID assignmentId, UUID studentId) {
    return jdbc
        .query(
            """
        SELECT * FROM attempt.attempts
        WHERE workspace_id = :workspace AND assignment_id = :assignment AND student_id = :student
          AND status = 'IN_PROGRESS'
        """,
            slot(workspaceId, assignmentId, studentId),
            this::mapAttempt)
        .stream()
        .findFirst();
  }

  @Override
  public int countUsed(UUID workspaceId, UUID assignmentId, UUID studentId) {
    return jdbc.queryForObject(
        """
        SELECT count(*) FROM attempt.attempts
        WHERE workspace_id = :workspace AND assignment_id = :assignment AND student_id = :student
        """,
        slot(workspaceId, assignmentId, studentId),
        Integer.class);
  }

  @Override
  public void markExpired(Attempt attempt) {
    jdbc.update(
        """
        UPDATE attempt.attempts SET status = 'EXPIRED'
        WHERE workspace_id = :workspace AND id = :id AND student_id = :student AND status = 'IN_PROGRESS'
        """,
        owner(attempt));
  }

  @Override
  public void insert(Attempt a) {
    jdbc.update(
        """
        INSERT INTO attempt.attempts (
          id, workspace_id, assignment_id, assessment_id, publication_id, policy_version,
          items_version, student_id, attempt_number, max_attempts, status, started_at, deadline,
          window_opens_at, window_closes_at, duration_seconds, shuffle_questions, shuffle_answers,
          accommodation_revision_id, extra_time_seconds
        ) VALUES (
          :id, :workspace, :assignment, :assessment, :publication, :policyVersion,
          :itemsVersion, :student, :number, :max, :status, :startedAt, :deadline,
          :opensAt, :closesAt, :duration, :shuffleQuestions, :shuffleAnswers,
          :accommodationRevisionId, :extraTimeSeconds
        )
        """,
        new MapSqlParameterSource(owner(a))
            .addValue("assignment", a.assignmentId())
            .addValue("assessment", a.assessmentId())
            .addValue("publication", a.publicationId())
            .addValue("policyVersion", a.policyVersion())
            .addValue("itemsVersion", a.itemsVersion())
            .addValue("number", a.attemptNumber())
            .addValue("max", a.maxAttempts())
            .addValue("status", a.status().name())
            .addValue("startedAt", a.startedAt().atOffset(ZoneOffset.UTC))
            .addValue("deadline", a.deadline().atOffset(ZoneOffset.UTC))
            .addValue("opensAt", a.windowOpensAt().atOffset(ZoneOffset.UTC))
            .addValue("closesAt", a.windowClosesAt().atOffset(ZoneOffset.UTC))
            .addValue("duration", a.durationSeconds())
            .addValue("shuffleQuestions", a.shuffleQuestions())
            .addValue("shuffleAnswers", a.shuffleAnswers())
            .addValue("accommodationRevisionId", a.accommodationRevisionId())
            .addValue("extraTimeSeconds", a.extraTimeSeconds()));
  }

  @Override
  public void insertItems(Attempt attempt, List<AttemptItem> items) {
    SqlParameterSource[] batch =
        items.stream()
            .map(
                item ->
                    new MapSqlParameterSource()
                        .addValue("workspace", attempt.workspaceId())
                        .addValue("id", attempt.id())
                        .addValue("position", item.position())
                        .addValue("question", item.questionId())
                        .addValue("version", item.questionVersion())
                        .addValue("points", item.points())
                        .addValue("answerOrder", json.writeValueAsString(item.answerOrder())))
            .toArray(SqlParameterSource[]::new);
    jdbc.batchUpdate(
        """
        INSERT INTO attempt.attempt_items (
          workspace_id, attempt_id, position, question_id, question_version, points, answer_order
        ) VALUES (:workspace, :id, :position, :question, :version, :points, CAST(:answerOrder AS jsonb))
        """,
        batch);
  }

  @Override
  public Optional<UUID> findStudent(UUID workspaceId, UUID attemptId) {
    return jdbc
        .queryForList(
            "SELECT student_id FROM attempt.attempts WHERE workspace_id = :workspace AND id = :id",
            Map.of("workspace", workspaceId, "id", attemptId),
            UUID.class)
        .stream()
        .findFirst();
  }

  @Override
  public Optional<Attempt> findOwned(UUID studentId, UUID attemptId) {
    // The account can own attempts across assignment workspaces. The caller rechecks the
    // returned workspace and publication against assignment eligibility before reading items.
    return jdbc
        .query(
            """
        SELECT * FROM attempt.attempts WHERE id = :id AND student_id = :student
        """,
            Map.of("id", attemptId, "student", studentId),
            this::mapAttempt)
        .stream()
        .findFirst();
  }

  @Override
  public Optional<Attempt> findSubmitted(UUID workspaceId, UUID assignmentId, UUID attemptId) {
    return jdbc
        .query(
            """
        SELECT * FROM attempt.attempts
        WHERE workspace_id = :workspace AND assignment_id = :assignment AND id = :id
          AND status = 'SUBMITTED'
        """,
            Map.of("workspace", workspaceId, "assignment", assignmentId, "id", attemptId),
            this::mapAttempt)
        .stream()
        .findFirst();
  }

  @Override
  public List<Attempt> forAssignment(UUID workspaceId, UUID assignmentId, boolean lock) {
    String query =
        """
        SELECT * FROM attempt.attempts
        WHERE workspace_id = :workspace AND assignment_id = :assignment
        """;
    return jdbc.query(
        query + (lock ? " ORDER BY id FOR UPDATE" : " AND status = 'SUBMITTED' ORDER BY id"),
        Map.of("workspace", workspaceId, "assignment", assignmentId),
        this::mapAttempt);
  }

  @Override
  public void lockPublication(UUID workspaceId, UUID publicationId, boolean exclusive) {
    // Shared for submission, exclusive for correction. Covers attempts created during a regrade.
    String function = exclusive ? "pg_advisory_xact_lock" : "pg_advisory_xact_lock_shared";
    jdbc.query(
        "SELECT " + function + "(hashtextextended(:publication, 143))",
        Map.of("publication", workspaceId + ":" + publicationId),
        rs -> {});
  }

  @Override
  public Optional<Attempt> findSubmitted(UUID workspaceId, UUID attemptId) {
    return jdbc
        .query(
            """
        SELECT * FROM attempt.attempts
        WHERE workspace_id = :workspace AND id = :id AND status = 'SUBMITTED'
        """,
            Map.of("workspace", workspaceId, "id", attemptId),
            this::mapAttempt)
        .stream()
        .findFirst();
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
            owner(attempt),
            UUID.class)
        .isEmpty();
  }

  @Override
  public Optional<AttemptStatus> lockStatus(Attempt attempt) {
    return jdbc
        .queryForList(
            """
        SELECT status FROM attempt.attempts
        WHERE workspace_id = :workspace AND id = :id AND student_id = :student
        FOR UPDATE
        """,
            owner(attempt),
            String.class)
        .stream()
        .findFirst()
        .map(AttemptStatus::valueOf);
  }

  @Override
  public boolean markSubmitted(Attempt attempt) {
    return jdbc.update(
            """
        UPDATE attempt.attempts SET status = 'SUBMITTED'
        WHERE workspace_id = :workspace AND id = :id AND student_id = :student
          AND status IN ('IN_PROGRESS', 'EXPIRED')
        """,
            owner(attempt))
        == 1;
  }

  @Override
  public List<AttemptItem> items(Attempt attempt) {
    return jdbc.query(
        """
        SELECT i.position, i.question_id, i.question_version, i.points, i.answer_order
        FROM attempt.attempt_items i
        JOIN attempt.attempts a ON a.workspace_id = i.workspace_id AND a.id = i.attempt_id
        WHERE i.workspace_id = :workspace AND i.attempt_id = :id AND a.student_id = :student
        ORDER BY i.position
        """,
        owner(attempt),
        (rs, row) ->
            new AttemptItem(
                rs.getInt("position"),
                rs.getObject("question_id", UUID.class),
                rs.getInt("question_version"),
                rs.getBigDecimal("points"),
                json.readValue(rs.getString("answer_order"), ANSWER_KEYS)));
  }

  private Attempt mapAttempt(ResultSet rs, int row) throws SQLException {
    return new Attempt(
        rs.getObject("id", UUID.class),
        rs.getObject("workspace_id", UUID.class),
        rs.getObject("assignment_id", UUID.class),
        rs.getObject("assessment_id", UUID.class),
        rs.getObject("publication_id", UUID.class),
        rs.getInt("policy_version"),
        rs.getInt("items_version"),
        rs.getObject("student_id", UUID.class),
        rs.getInt("attempt_number"),
        rs.getInt("max_attempts"),
        AttemptStatus.valueOf(rs.getString("status")),
        instant(rs, "started_at"),
        instant(rs, "deadline"),
        instant(rs, "window_opens_at"),
        instant(rs, "window_closes_at"),
        rs.getInt("duration_seconds"),
        rs.getBoolean("shuffle_questions"),
        rs.getBoolean("shuffle_answers"),
        rs.getObject("accommodation_revision_id", UUID.class),
        rs.getInt("extra_time_seconds"));
  }

  private Instant instant(ResultSet rs, String column) throws SQLException {
    return rs.getObject(column, OffsetDateTime.class).toInstant();
  }

  private Map<String, UUID> slot(UUID workspace, UUID assignment, UUID student) {
    return Map.of("workspace", workspace, "assignment", assignment, "student", student);
  }

  private Map<String, UUID> owner(Attempt attempt) {
    return Map.of(
        "id", attempt.id(), "workspace", attempt.workspaceId(), "student", attempt.studentId());
  }
}
