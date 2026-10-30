package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumChangeEntity;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaCurriculumChangeRepository extends JpaRepository<CurriculumChangeEntity, UUID> {
  Page<CurriculumChangeEntity> findByWorkspaceIdAndSubjectIdOrderByOccurredAtDescIdDesc(
      UUID workspaceId, UUID subjectId, Pageable pageable);

  Page<CurriculumChangeEntity> findByWorkspaceIdAndNodeIdOrderByOccurredAtDescIdDesc(
      UUID workspaceId, UUID nodeId, Pageable pageable);
}
