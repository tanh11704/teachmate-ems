package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.attempt.application.port.out.AttemptReviewStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.application.query.AttemptView;
import com.ems.teachmate.attempt.application.query.AttemptView.ItemView;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent.Option;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AttemptSnapshotReader {
  private final QuestionSnapshotUseCase questions;
  private final AttemptReviewStore reviews;
  private final AttemptSubmissionStore submissions;

  AttemptQuestionContent question(
      TenantContext request, Attempt attempt, UUID questionId, int questionVersion) {
    // The assignment workspace was resolved by the server after checking membership and
    // eligibility.
    TenantContext scope =
        new TenantContext(attempt.workspaceId(), request.accountId(), request.correlationId());
    try {
      AttemptQuestionContent pinned =
          questions.contentForAttempt(scope, attempt.publicationId(), attempt.id(), questionId);
      if (pinned.version() != questionVersion)
        throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
      return pinned;
    } catch (QuestionAccessDeniedException | QuestionNotFoundException failure) {
      throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE, failure);
    }
  }

  AttemptView view(
      Attempt attempt,
      String title,
      AssessmentType type,
      List<AttemptItem> items,
      List<AttemptAnswer> answers,
      Function<AttemptItem, AttemptQuestionContent> content,
      Instant now) {
    Map<UUID, AttemptAnswer> byQuestion =
        answers.stream().collect(Collectors.toMap(AttemptAnswer::questionId, Function.identity()));
    AttemptStatus status = attempt.status();
    if (status == AttemptStatus.IN_PROGRESS && attempt.expiredAt(now)) {
      status = AttemptStatus.EXPIRED;
    }
    Instant submittedAt =
        status == AttemptStatus.SUBMITTED
            ? submissions
                .find(attempt)
                .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE))
                .receipt()
                .submittedAt()
            : null;
    return new AttemptView(
        attempt.id(),
        attempt.assignmentId(),
        attempt.attemptNumber(),
        attempt.maxAttempts(),
        status,
        attempt.startedAt(),
        attempt.deadline(),
        attempt.deadlineExtendedBeyondClose(),
        now,
        attempt.durationSeconds(),
        title,
        type,
        reviews.find(attempt),
        items.stream()
            .map(
                item ->
                    new ItemView(
                        item.position(),
                        reorder(item, content.apply(item)),
                        byQuestion.get(item.questionId())))
            .toList(),
        submittedAt);
  }

  private AttemptQuestionContent reorder(AttemptItem item, AttemptQuestionContent question) {
    Map<String, Option> byKey =
        question.answerItems().stream()
            .collect(Collectors.toMap(Option::itemKey, Function.identity()));
    List<Option> ordered = new ArrayList<>(item.answerOrder().size());
    for (String key : item.answerOrder()) {
      Option option = byKey.remove(key);
      if (option == null) throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
      ordered.add(option);
    }
    if (!byKey.isEmpty()) throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
    return new AttemptQuestionContent(
        question.questionId(),
        question.version(),
        question.content(),
        question.type(),
        ordered,
        question.shortAnswerMaxLength(),
        question.expectedTimeSeconds());
  }
}
