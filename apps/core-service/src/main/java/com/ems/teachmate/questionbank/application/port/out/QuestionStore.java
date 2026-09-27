package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.Optional;
import java.util.UUID;

public interface QuestionStore {
  Question save(Question question);

  Optional<Question> findById(UUID workspaceId, UUID questionId);

  QuestionPage search(
      UUID workspaceId, String query, CognitiveLevel cognitiveLevel, int page, int size);
}
