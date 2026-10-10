package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionAuditEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaQuestionAuditRepository extends JpaRepository<QuestionAuditEntity, UUID> {
  List<QuestionAuditEntity> findByWorkspaceIdAndQuestionIdOrderByVersionDesc(
      UUID workspaceId, UUID questionId);
}
