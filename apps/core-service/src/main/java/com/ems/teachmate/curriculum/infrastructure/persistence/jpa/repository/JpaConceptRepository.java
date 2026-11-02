package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.ConceptEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface JpaConceptRepository extends JpaRepository<ConceptEntity, UUID> {
  Optional<ConceptEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from ConceptEntity c where c.workspaceId = :workspaceId and c.id = :conceptId")
  Optional<ConceptEntity> findForUpdate(UUID workspaceId, UUID conceptId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select c from ConceptEntity c where c.workspaceId = :workspaceId and c.topicId = :lessonId order by c.id")
  List<ConceptEntity> findByLessonForUpdate(UUID workspaceId, UUID lessonId);

  List<ConceptEntity> findByWorkspaceIdAndTopicIdOrderBySortOrderAscIdAsc(
      UUID workspaceId, UUID topicId);

  List<ConceptEntity> findByWorkspaceIdAndSubjectIdOrderBySortOrderAscIdAsc(
      UUID workspaceId, UUID subjectId);
}
