package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionImportEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;

public interface JpaQuestionImportRepository extends JpaRepository<QuestionImportEntity, UUID> {
  Optional<QuestionImportEntity> findByIdAndWorkspaceIdAndOwnerId(
      UUID id, UUID workspaceId, UUID ownerId);

  Optional<QuestionImportEntity> findByWorkspaceIdAndOwnerIdAndRequestKey(
      UUID workspaceId, UUID ownerId, UUID requestKey);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select i from QuestionImportEntity i where i.id = :id and i.workspaceId = :workspaceId and i.ownerId = :ownerId")
  Optional<QuestionImportEntity> lock(UUID id, UUID workspaceId, UUID ownerId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i from QuestionImportEntity i where i.id=:id")
  Optional<QuestionImportEntity> lockInternal(UUID id);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "update QuestionImportEntity i set i.status=com.ems.teachmate.questionbank.domain.model.ImportStatus.PROCESSING, i.leaseUntil=:lease, i.attempts=i.attempts+1, i.updatedAt=:now where i.id=:id and i.status=com.ems.teachmate.questionbank.domain.model.ImportStatus.QUEUED")
  int claim(UUID id, Instant now, Instant lease);
}
