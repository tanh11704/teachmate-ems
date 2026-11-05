package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionRevisionEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaQuestionRevisionRepository
    extends JpaRepository<QuestionRevisionEntity, QuestionRevisionEntity.Key> {
  long countByWorkspaceIdAndQuestionId(UUID workspaceId, UUID questionId);
}
