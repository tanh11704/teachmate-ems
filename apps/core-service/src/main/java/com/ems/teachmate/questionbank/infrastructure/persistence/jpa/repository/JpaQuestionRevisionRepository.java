package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionRevisionEntity;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaQuestionRevisionRepository
    extends JpaRepository<QuestionRevisionEntity, QuestionRevisionEntity.Key> {
  @Query(
      """
      select r from QuestionRevisionEntity r
      where r.workspaceId = :workspaceId and r.questionId in :questionIds
        and exists (
          select 1 from QuestionPublicationEntity p
          where p.workspaceId = r.workspaceId and p.assessmentId = :publicationId
            and p.questionId = r.questionId and p.version = r.version)
      """)
  List<QuestionRevisionEntity> findPinned(
      UUID workspaceId, UUID publicationId, Collection<UUID> questionIds);

  long countByWorkspaceIdAndQuestionId(UUID workspaceId, UUID questionId);
}
