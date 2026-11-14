package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.Optional;
import java.util.UUID;

public interface QuestionStore {
  java.util.List<Question> findDistributableCandidates(
      UUID workspaceId,
      UUID accountId,
      UUID conceptId,
      com.ems.teachmate.questionbank.domain.model.CognitiveLevel level,
      int limit);

  void delete(Question question);

  Question save(Question question);

  Optional<Question> findById(UUID workspaceId, UUID questionId);

  Optional<Question> findForUpdate(UUID workspaceId, UUID questionId);

  Optional<UUID> findDuplicate(UUID workspaceId, String normalizedContent);

  QuestionPage search(QuestionSearchCriteria criteria);
}
