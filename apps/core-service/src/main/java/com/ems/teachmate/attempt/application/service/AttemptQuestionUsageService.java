package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.attempt.application.port.in.QuestionUsageRecorder;
import com.ems.teachmate.attempt.application.port.out.AttemptQuestionUsageStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AttemptQuestionUsageService implements QuestionUsageRecorder {
  private final AttemptQuestionUsageStore usage;

  @Override
  @Transactional
  public void recordOpened(
      UUID workspaceId,
      UUID attemptId,
      QuestionVersionRef version,
      UUID eventId,
      Instant occurredAt) {
    requireVersions(workspaceId, attemptId, Set.of(version));
    usage.insertOpened(workspaceId, attemptId, version.questionId(), eventId, occurredAt);
  }

  @Override
  @Transactional
  public void recordAnswered(
      UUID workspaceId,
      UUID attemptId,
      Set<QuestionVersionRef> answeredVersions,
      Instant submittedAt) {
    Set<QuestionVersionRef> versions = Set.copyOf(answeredVersions);
    requireVersions(workspaceId, attemptId, versions);
    if (versions.isEmpty()) return;
    Set<UUID> questions =
        versions.stream().map(QuestionVersionRef::questionId).collect(Collectors.toSet());
    usage.insertAnswered(workspaceId, attemptId, questions, submittedAt);
  }

  private void requireVersions(
      UUID workspaceId, UUID attemptId, Set<QuestionVersionRef> requested) {
    Set<QuestionVersionRef> snapshot =
        usage
            .snapshotVersions(workspaceId, attemptId)
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_NOT_FOUND));
    if (!snapshot.containsAll(requested))
      throw new AttemptException(AttemptError.ATTEMPT_ITEM_NOT_FOUND);
  }
}
