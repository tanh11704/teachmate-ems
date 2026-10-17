package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionAttemptUsageEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface JpaQuestionAttemptUsageRepository
    extends JpaRepository<QuestionAttemptUsageEntity, QuestionAttemptUsageEntity.Key> {
  // PostgreSQL atomic insert preserves idempotency under concurrent retries.
  @Modifying
  @Query(
      value =
          "INSERT INTO questionbank.question_attempt_usage(workspace_id,assessment_id,attempt_id,question_id,version) SELECT workspace_id,assessment_id,:attemptId,question_id,version FROM questionbank.question_publications WHERE workspace_id=:workspaceId AND assessment_id=:assessmentId AND question_id=:questionId ON CONFLICT DO NOTHING",
      nativeQuery = true)
  int insertIfAbsent(UUID workspaceId, UUID assessmentId, UUID attemptId, UUID questionId);
}
