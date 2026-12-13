package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.attempt.application.port.out.AttemptQuestionUsageStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionUsageFacts;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcAttemptQuestionUsageStore implements AttemptQuestionUsageStore, QuestionUsageFacts {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<Set<QuestionVersionRef>> snapshotVersions(UUID workspaceId, UUID attemptId) {
    return jdbc.query(
        """
        SELECT i.question_id, i.question_version
        FROM attempt.attempts a
        LEFT JOIN attempt.attempt_items i
          ON i.workspace_id = a.workspace_id AND i.attempt_id = a.id
        WHERE a.workspace_id = :workspace AND a.id = :attempt
        """,
        Map.of("workspace", workspaceId, "attempt", attemptId),
        rows -> {
          if (!rows.next()) return Optional.empty();
          Set<QuestionVersionRef> versions = new HashSet<>();
          do {
            UUID questionId = rows.getObject("question_id", UUID.class);
            if (questionId != null)
              versions.add(new QuestionVersionRef(questionId, rows.getInt("question_version")));
          } while (rows.next());
          return Optional.of(versions);
        });
  }

  @Override
  public void insertOpened(
      UUID workspaceId, UUID attemptId, UUID questionId, UUID eventId, Instant occurredAt) {
    jdbc.update(
        """
        INSERT INTO attempt.question_exposures
          (workspace_id, attempt_id, question_id, event_id, occurred_at)
        VALUES (:workspace, :attempt, :question, :event, :occurredAt)
        ON CONFLICT DO NOTHING
        """,
        Map.of(
            "workspace",
            workspaceId,
            "attempt",
            attemptId,
            "question",
            questionId,
            "event",
            eventId,
            "occurredAt",
            occurredAt.atOffset(ZoneOffset.UTC)));
  }

  @Override
  public void insertAnswered(
      UUID workspaceId, UUID attemptId, Set<UUID> questionIds, Instant submittedAt) {
    jdbc.update(
        """
        INSERT INTO attempt.question_submission_answers
          (workspace_id, attempt_id, question_id, submitted_at)
        SELECT workspace_id, attempt_id, question_id, :submittedAt
        FROM attempt.attempt_items
        WHERE workspace_id = :workspace AND attempt_id = :attempt AND question_id IN (:questions)
        ORDER BY question_id
        ON CONFLICT (workspace_id, attempt_id, question_id) DO NOTHING
        """,
        Map.of(
            "workspace",
            workspaceId,
            "attempt",
            attemptId,
            "questions",
            questionIds,
            "submittedAt",
            submittedAt.atOffset(ZoneOffset.UTC)));
  }

  @Override
  public Counts count(UUID workspaceId, QuestionVersionRef version) {
    return jdbc.queryForObject(
        """
        SELECT count(e.attempt_id) AS exposures, count(a.attempt_id) AS answers
        FROM attempt.attempt_items i
        LEFT JOIN attempt.question_exposures e USING (workspace_id, attempt_id, question_id)
        LEFT JOIN attempt.question_submission_answers a USING (workspace_id, attempt_id, question_id)
        WHERE i.workspace_id = :workspace AND i.question_id = :question AND i.question_version = :version
        """,
        Map.of(
            "workspace",
            workspaceId,
            "question",
            version.questionId(),
            "version",
            version.version()),
        (row, index) -> new Counts(row.getLong("exposures"), row.getLong("answers")));
  }
}
