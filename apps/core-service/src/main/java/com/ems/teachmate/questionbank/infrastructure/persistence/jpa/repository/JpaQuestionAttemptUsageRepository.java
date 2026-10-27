package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionAttemptUsageEntity;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface JpaQuestionAttemptUsageRepository
    extends JpaRepository<QuestionAttemptUsageEntity, QuestionAttemptUsageEntity.Key> {
  Page<QuestionAttemptUsageEntity> findByWorkspaceIdAndQuestionIdAndVersion(
      UUID workspaceId, UUID questionId, int version, Pageable pageable);

  Page<QuestionAttemptUsageEntity> findByWorkspaceIdAndAssessmentIdAndQuestionIdAndVersion(
      UUID workspaceId, UUID assessmentId, UUID questionId, int version, Pageable pageable);

  boolean existsByWorkspaceIdAndQuestionId(UUID workspaceId, UUID questionId);

  @Query(
      value =
          "SELECT EXISTS (SELECT 1 FROM questionbank.question_statistic_contributions c JOIN questionbank.questions q ON q.id=c.question_id WHERE q.workspace_id=:workspaceId AND q.id=:questionId)",
      nativeQuery = true)
  boolean hasLegacyAttemptHistory(UUID workspaceId, UUID questionId);

  // PostgreSQL atomic insert preserves idempotency under concurrent retries.
  @Modifying
  @Query(
      value =
          "INSERT INTO questionbank.question_attempt_usage(workspace_id,assessment_id,attempt_id,question_id,version) SELECT workspace_id,assessment_id,:attemptId,question_id,version FROM questionbank.question_publications WHERE workspace_id=:workspaceId AND assessment_id=:assessmentId AND question_id=:questionId ON CONFLICT DO NOTHING",
      nativeQuery = true)
  int insertIfAbsent(UUID workspaceId, UUID assessmentId, UUID attemptId, UUID questionId);
}
