package com.ems.teachmate.attempt.infrastructure.questionbank;

import com.ems.teachmate.attempt.application.port.out.AttemptGradingKeys;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.query.QuestionGradingKey;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.model.AnswerItem;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class QuestionbankGradingKeys implements AttemptGradingKeys {
  private final QuestionSnapshotUseCase questions;

  @Override
  public GradingKey forSubmittedAttempt(
      TenantContext tenant, Attempt attempt, UUID questionId, int questionVersion) {
    TenantContext scope =
        new TenantContext(attempt.workspaceId(), tenant.accountId(), tenant.correlationId());
    try {
      return map(
          questions.gradingKeyForAttempt(scope, attempt.publicationId(), attempt.id(), questionId),
          questionVersion);
    } catch (QuestionAccessDeniedException | QuestionNotFoundException failure) {
      throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE, failure);
    }
  }

  @Override
  public GradingKey forReviewer(
      TenantContext tenant, UUID publicationId, UUID questionId, int questionVersion) {
    try {
      return map(questions.gradingKey(tenant, publicationId, questionId), questionVersion);
    } catch (QuestionAccessDeniedException | QuestionNotFoundException failure) {
      throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE, failure);
    }
  }

  private GradingKey map(QuestionGradingKey key, int version) {
    if (key.version() != version)
      throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
    String choice =
        key.type() == QuestionType.MULTIPLE_CHOICE
            ? key.answerItems().stream()
                .filter(AnswerItem::correct)
                .map(AnswerItem::itemKey)
                .findFirst()
                .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE))
            : null;
    Map<String, Boolean> statements =
        key.type() == QuestionType.TRUE_FALSE
            ? key.answerItems().stream()
                .collect(Collectors.toMap(AnswerItem::itemKey, AnswerItem::correct))
            : Map.of();
    return new GradingKey(key.type(), choice, statements, key.shortAnswer(), key.gradingGuide());
  }
}
