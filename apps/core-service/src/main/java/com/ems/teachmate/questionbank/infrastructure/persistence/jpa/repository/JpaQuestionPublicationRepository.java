package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionPublicationEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface JpaQuestionPublicationRepository
    extends JpaRepository<QuestionPublicationEntity, QuestionPublicationEntity.Key> {
  boolean existsByWorkspaceIdAndQuestionId(UUID workspaceId, UUID questionId);

  long countByWorkspaceIdAndQuestionIdAndVersion(UUID workspaceId, UUID questionId, int version);

  // PostgreSQL atomic insert preserves idempotency under concurrent retries.
  @Modifying
  @Query(
      value =
          "INSERT INTO questionbank.question_publications(workspace_id,assessment_id,question_id,version) VALUES (:workspaceId,:assessmentId,:questionId,:version) ON CONFLICT DO NOTHING",
      nativeQuery = true)
  int insertIfAbsent(UUID workspaceId, UUID assessmentId, UUID questionId, int version);
}
