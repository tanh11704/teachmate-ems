package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.SubjectEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface JpaSubjectRepository
    extends JpaRepository<SubjectEntity, UUID>, JpaSpecificationExecutor<SubjectEntity> {
  Optional<SubjectEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from SubjectEntity s where s.workspaceId = :workspaceId and s.id = :subjectId")
  Optional<SubjectEntity> findForUpdate(UUID workspaceId, UUID subjectId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      select s from SubjectEntity s
      where s.workspaceId = :workspaceId
        and s.id = (select t.subjectId from TopicEntity t
                    where t.workspaceId = :workspaceId and t.id = :topicId)
      """)
  Optional<SubjectEntity> findForUpdateByTopic(UUID workspaceId, UUID topicId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      select s from SubjectEntity s
      where s.workspaceId = :workspaceId
        and s.id = (select c.subjectId from ConceptEntity c
                    where c.workspaceId = :workspaceId and c.id = :conceptId)
      """)
  Optional<SubjectEntity> findForUpdateByConcept(UUID workspaceId, UUID conceptId);
}
