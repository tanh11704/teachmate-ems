package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.ConceptEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaConceptRepository extends JpaRepository<ConceptEntity, UUID> {
  Optional<ConceptEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

  List<ConceptEntity> findByWorkspaceIdAndTopicIdOrderBySortOrderAscIdAsc(
      UUID workspaceId, UUID topicId);

  List<ConceptEntity> findByWorkspaceIdAndSubjectIdOrderBySortOrderAscIdAsc(
      UUID workspaceId, UUID subjectId);
}
