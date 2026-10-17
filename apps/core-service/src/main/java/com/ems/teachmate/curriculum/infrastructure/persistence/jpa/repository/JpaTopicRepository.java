package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.TopicEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaTopicRepository extends JpaRepository<TopicEntity, UUID> {
  Optional<TopicEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  List<TopicEntity> findByWorkspaceIdAndSubjectIdAndParentIdIsNullOrderBySortOrderAscIdAsc(
      UUID workspaceId, UUID subjectId);

  List<TopicEntity> findByWorkspaceIdAndSubjectIdAndParentIdOrderBySortOrderAscIdAsc(
      UUID workspaceId, UUID subjectId, UUID parentId);

  List<TopicEntity> findByWorkspaceIdAndSubjectIdOrderBySortOrderAscIdAsc(
      UUID workspaceId, UUID subjectId);
}
