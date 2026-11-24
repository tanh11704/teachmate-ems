package com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.AssessmentPublicationItemEntity;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssessmentPublicationItemRepository
    extends JpaRepository<AssessmentPublicationItemEntity, AssessmentPublicationItemEntity.Key> {
  List<AssessmentPublicationItemEntity> findByWorkspaceIdAndPublicationIdOrderByPosition(
      UUID workspaceId, UUID publicationId);
}
