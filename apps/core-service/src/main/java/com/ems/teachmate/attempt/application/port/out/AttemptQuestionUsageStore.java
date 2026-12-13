package com.ems.teachmate.attempt.application.port.out;

import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface AttemptQuestionUsageStore {
  Optional<Set<QuestionVersionRef>> snapshotVersions(UUID workspaceId, UUID attemptId);

  void insertOpened(
      UUID workspaceId, UUID attemptId, UUID questionId, UUID eventId, Instant occurredAt);

  void insertAnswered(UUID workspaceId, UUID attemptId, Set<UUID> questionIds, Instant submittedAt);
}
