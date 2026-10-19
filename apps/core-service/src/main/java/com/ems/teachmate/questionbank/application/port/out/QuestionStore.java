package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.Optional;
import java.util.UUID;

public interface QuestionStore {
  void delete(Question question);

  Question save(Question question);

  Optional<Question> findById(UUID workspaceId, UUID questionId);

  Optional<Question> findForUpdate(UUID workspaceId, UUID questionId);

  QuestionPage search(QuestionSearchCriteria criteria);
}
