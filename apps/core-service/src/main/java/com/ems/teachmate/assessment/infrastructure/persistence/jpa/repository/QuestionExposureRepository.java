package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.QuestionExposureEntity;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.Repository;

public interface QuestionExposureRepository
    extends Repository<QuestionExposureEntity, QuestionExposureEntity.Key> {
  interface HistoryRow {
    UUID getQuestionId();

    int getExposureCount();

    Instant getLastExposedAt();

    String getLastOutcome();
  }

  @Query(
      value =
          """
      SELECT question_id AS "questionId", count(*) AS "exposureCount", max(exposed_at) AS "lastExposedAt",
        (array_agg(outcome ORDER BY outcome_recorded_at DESC, exposed_at DESC, attempt_id DESC)
          FILTER (WHERE outcome IS NOT NULL))[1] AS "lastOutcome"
      FROM assessment.question_exposures
      WHERE workspace_id = :tenantId AND student_account_id = :studentId AND question_id IN (:questionIds)
      GROUP BY question_id
      """,
      nativeQuery = true)
  List<HistoryRow> history(UUID tenantId, UUID studentId, Collection<UUID> questionIds);

  @Modifying
  @Query(
      value =
          """
      INSERT INTO assessment.question_exposures
        (workspace_id, student_account_id, attempt_id, question_id, exposed_at)
      VALUES (:tenantId, :studentId, :attemptId, :questionId, :submittedAt)
      ON CONFLICT (workspace_id, attempt_id, question_id) DO NOTHING
      """,
      nativeQuery = true)
  int record(UUID tenantId, UUID studentId, UUID attemptId, UUID questionId, Instant submittedAt);

  @Modifying
  @Query(
      value =
          """
      UPDATE assessment.question_exposures SET outcome = :outcome, outcome_recorded_at = :recordedAt
      WHERE workspace_id = :tenantId AND attempt_id = :attemptId AND question_id = :questionId
        AND (outcome_recorded_at IS NULL OR outcome_recorded_at < :recordedAt)
      """,
      nativeQuery = true)
  int outcome(UUID tenantId, UUID attemptId, UUID questionId, String outcome, Instant recordedAt);

  @Modifying
  @Query(
      value =
          """
      UPDATE assessment.question_exposures SET outcome = :outcome, outcome_recorded_at = :recordedAt
      WHERE workspace_id = :tenantId AND attempt_id = :attemptId AND question_id = :questionId
      """,
      nativeQuery = true)
  int revise(UUID tenantId, UUID attemptId, UUID questionId, String outcome, Instant recordedAt);
}
