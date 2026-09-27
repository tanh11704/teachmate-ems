package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface JpaQuestionRepository
    extends JpaRepository<QuestionEntity, UUID>, JpaSpecificationExecutor<QuestionEntity> {
  Optional<QuestionEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
}
