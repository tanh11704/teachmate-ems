package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.RecordQuestionOutcomes;
import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.attempt.application.port.in.ScoreAttempt;
import com.ems.teachmate.attempt.application.port.out.AttemptAnswerStore;
import com.ems.teachmate.attempt.application.port.out.AttemptGradingKeys;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.attempt.domain.service.AutoGrader;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AttemptScoringService implements ScoreAttempt {
  private final AttemptScoreStore scores;
  private final AttemptStore attempts;
  private final AttemptAnswerStore answers;
  private final AttemptGradingKeys keys;
  private final RecordQuestionOutcomes exposures;
  private final DomainEventPublisher events;
  private final Clock clock;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public AttemptScore score(TenantContext tenant, Attempt attempt, Instant submittedAt) {
    if (!tenant.accountId().equals(attempt.studentId()))
      throw new AttemptException(AttemptError.ATTEMPT_NOT_FOUND);
    Optional<AttemptScore> existing = scores.latest(attempt.workspaceId(), attempt.id());
    if (existing.isPresent()) return existing.get();
    Map<UUID, AttemptAnswer> saved =
        answers.findAll(attempt).stream()
            .collect(Collectors.toMap(AttemptAnswer::questionId, Function.identity()));
    List<ItemResult> items =
        attempts.items(attempt).stream()
            .map(
                item -> {
                  AttemptAnswer answer = saved.get(item.questionId());
                  return AutoGrader.grade(
                      item,
                      keys.forSubmittedAttempt(
                          tenant, attempt, item.questionId(), item.questionVersion()),
                      answer == null ? null : answer.answer());
                })
            .toList();
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    AttemptScore result = AttemptScore.of(attempt.id(), 1, now, items);
    if (!scores.insertIfAbsent(attempt, result)) {
      return scores
          .latest(attempt.workspaceId(), attempt.id())
          .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE));
    }
    TenantContext scope =
        new TenantContext(attempt.workspaceId(), attempt.studentId(), tenant.correlationId());
    for (ItemResult item : items) {
      ExposureOutcome outcome =
          switch (item.outcome()) {
            case CORRECT -> ExposureOutcome.CORRECT;
            case PARTIALLY_CORRECT, INCORRECT, UNANSWERED -> ExposureOutcome.INCORRECT;
            case PENDING_MANUAL_REVIEW -> null;
          };
      exposures.record(scope, attempt.id(), item.questionId(), submittedAt, outcome, now);
    }
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "attempt.scored",
            1,
            attempt.workspaceId(),
            attempt.id(),
            now,
            now,
            tenant.correlationId(),
            null,
            "core-service",
            Map.of(
                "attemptId",
                attempt.id().toString(),
                "score",
                result.autoScore(),
                "maxScore",
                result.maxScore(),
                "status",
                result.status().name(),
                "scoreVersion",
                result.scoreVersion(),
                "itemResults",
                items.stream()
                    .map(
                        item ->
                            new ScoredItem(
                                item.questionId(),
                                item.outcome().name(),
                                item.score(),
                                item.maxScore()))
                    .toList())));
    return result;
  }

  private record ScoredItem(
      UUID questionId, String outcome, BigDecimal score, BigDecimal maxScore) {}
}
