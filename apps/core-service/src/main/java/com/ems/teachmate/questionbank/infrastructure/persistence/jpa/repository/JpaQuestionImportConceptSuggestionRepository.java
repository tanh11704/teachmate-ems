package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.questionbank.domain.model.SuggestionStatus;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionImportConceptSuggestionEntity;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface JpaQuestionImportConceptSuggestionRepository
    extends Repository<QuestionImportConceptSuggestionEntity, UUID> {

  List<QuestionImportConceptSuggestionEntity> findByWorkspaceIdAndImportIdAndStatusIn(
      UUID workspaceId, UUID importId, Collection<SuggestionStatus> statuses);

  List<QuestionImportConceptSuggestionEntity> findByWorkspaceIdAndImportIdAndIdIn(
      UUID workspaceId, UUID importId, Collection<UUID> ids);
}
