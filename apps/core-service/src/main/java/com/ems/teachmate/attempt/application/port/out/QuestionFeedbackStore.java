package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.QuestionFeedback;
import com.ems.teachmate.attempt.domain.model.Regrade;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QuestionFeedbackStore {
  boolean insert(UUID workspaceId, QuestionFeedback feedback);

  List<QuestionFeedback> forAttempt(Attempt attempt);

  Optional<QuestionFeedback> find(Attempt attempt, UUID questionId);

  List<QuestionFeedback> forAssignment(UUID workspaceId, UUID assignmentId);

  Optional<QuestionFeedback> findForAssignment(
      UUID workspaceId, UUID assignmentId, UUID feedbackId);

  boolean dismiss(
      UUID workspaceId, UUID assignmentId, UUID feedbackId, UUID actor, Instant now, String note);

  void resolve(UUID workspaceId, Regrade regrade);
}
