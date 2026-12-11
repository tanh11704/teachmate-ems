package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.attempt.application.port.in.AttemptAnswers;
import com.ems.teachmate.attempt.application.port.out.AttemptAnswerStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.attempt.domain.service.AnswerRules;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class AttemptAnswerService implements AttemptAnswers {
  private final OwnedAttemptLoader owned;
  private final AttemptStore attempts;
  private final AttemptSnapshotReader snapshots;
  private final AttemptAnswerStore answers;
  private final Clock clock;

  @Override
  public AttemptAnswer save(
      TenantContext tenant, UUID attemptId, UUID questionId, AnswerCommand command) {
    return write(tenant, attemptId, questionId, command);
  }

  @Override
  public AttemptAnswer clear(TenantContext tenant, UUID attemptId, UUID questionId) {
    return write(tenant, attemptId, questionId, null);
  }

  private AttemptAnswer write(
      TenantContext tenant, UUID attemptId, UUID questionId, AnswerCommand command) {
    Attempt attempt = owned.load(tenant, attemptId);
    Instant now = clock.instant();
    if (attempt.status() != AttemptStatus.IN_PROGRESS || attempt.expiredAt(now))
      throw new AttemptException(AttemptError.ATTEMPT_NOT_IN_PROGRESS);
    AttemptItem item =
        attempts.items(attempt).stream()
            .filter(candidate -> candidate.questionId().equals(questionId))
            .findFirst()
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_ITEM_NOT_FOUND));
    AttemptQuestionContent question =
        snapshots.question(tenant, attempt, questionId, item.questionVersion());
    AnswerRules.requireSupported(question.type());
    AnswerValue answer =
        command == null
            ? null
            : AnswerRules.validate(
                question.type(),
                item.answerOrder(),
                question.shortAnswerMaxLength(),
                command.selectedKey(),
                command.statements(),
                command.text());
    return answers.upsert(attempt, questionId, answer, now);
  }
}
