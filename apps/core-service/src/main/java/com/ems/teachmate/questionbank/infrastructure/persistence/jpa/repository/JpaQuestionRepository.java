package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface JpaQuestionRepository
    extends JpaRepository<QuestionEntity, UUID>, JpaSpecificationExecutor<QuestionEntity> {
  @Query(
      value =
          "select id from questionbank.questions where workspace_id = :workspaceId and lower(regexp_replace(trim(content), '\\s+', ' ', 'g')) = :normalizedContent order by id limit 1",
      nativeQuery = true)
  Optional<UUID> findDuplicate(UUID workspaceId, String normalizedContent);

  Optional<QuestionEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select q from QuestionEntity q where q.workspaceId = :workspaceId and q.id = :questionId")
  Optional<QuestionEntity> findForUpdate(UUID workspaceId, UUID questionId);
}
