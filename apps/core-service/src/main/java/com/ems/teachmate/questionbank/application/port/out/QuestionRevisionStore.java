package com.ems.teachmate.questionbank.application.port.out;

import com.ems.teachmate.questionbank.domain.model.Question;
import java.util.*;

public interface QuestionRevisionStore {
  void append(Question question);

  Optional<Question> find(UUID workspaceId, UUID questionId, int version);

  Optional<Question> published(UUID workspaceId, UUID assessmentId, UUID questionId);

  void pin(UUID workspaceId, UUID assessmentId, UUID questionId, int version);

  void recordAttempt(UUID workspaceId, UUID assessmentId, UUID attemptId, UUID questionId);
}
