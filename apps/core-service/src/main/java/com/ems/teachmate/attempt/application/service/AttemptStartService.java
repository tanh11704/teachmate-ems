package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement;
import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement.StartDecision;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.StartableAssignment;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentItem;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.attempt.application.port.in.StartAttempt;
import com.ems.teachmate.attempt.application.port.out.AttemptAnswerStore;
import com.ems.teachmate.attempt.application.port.out.AttemptRandom;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.ProcessingConsent;
import com.ems.teachmate.attempt.application.port.out.TakerAccess;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.*;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent.Option;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AttemptStartService implements StartAttempt {
  private final TakerAccess access;
  private final AttemptStartSource source;
  private final AssignmentEligibility eligibility;
  private final AttemptStore store;
  private final AttemptAnswerStore answers;
  private final AttemptPolicyEnforcement enforcement;
  private final AttemptSnapshotReader snapshots;
  private final AttemptRandom random;
  private final AttemptStartedEvents events;
  private final Clock clock;
  private final ProcessingConsent processingConsent;

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = StartRejected.class)
  public Result start(TenantContext tenant, UUID assignmentId) {
    if (!access.canTake(tenant)) throw new AttemptException(AttemptError.ASSESSMENT_ACCESS_DENIED);
    UUID studentId = tenant.accountId();
    processingConsent.requireAllowed(studentId);
    StartableAssignment assignment =
        source
            .load(studentId, assignmentId)
            .orElseThrow(() -> new AttemptException(AttemptError.ASSIGNMENT_NOT_FOUND));
    UUID workspaceId = assignment.workspaceId();
    store.lockSlot(workspaceId, assignmentId, studentId);
    Instant now = clock.instant();
    if (!eligibility.check(studentId, assignmentId, now).eligible())
      throw new AttemptException(AttemptError.ASSIGNMENT_NOT_FOUND);

    Attempt active = store.findInProgress(workspaceId, assignmentId, studentId).orElse(null);
    if (active != null) {
      if (!active.expiredAt(now)) {
        return new Result(
            snapshots.view(
                active,
                assignment.title(),
                assignment.type(),
                store.items(active),
                answers.findAll(active),
                item ->
                    snapshots.question(tenant, active, item.questionId(), item.questionVersion()),
                now),
            false);
      }
      store.markExpired(active);
    }

    int used = store.countUsed(workspaceId, assignmentId, studentId);
    PolicySnapshot effective = effectivePolicy(assignment);
    StartDecision decision = decide(effective, used);
    AssessmentPolicy policy = effective.policy();
    Attempt attempt =
        new Attempt(
            UUID.randomUUID(),
            workspaceId,
            assignmentId,
            assignment.assessmentId(),
            assignment.publicationId(),
            decision.policyVersion(),
            assignment.itemsVersion(),
            studentId,
            used + 1,
            policy.maxAttempts(),
            AttemptStatus.IN_PROGRESS,
            decision.startedAt().truncatedTo(ChronoUnit.MICROS),
            decision.deadline().truncatedTo(ChronoUnit.MICROS),
            policy.opensAt(),
            policy.closesAt(),
            policy.durationSeconds(),
            policy.shuffleQuestions(),
            policy.shuffleAnswers());
    try {
      store.insert(attempt);
    } catch (DataIntegrityViolationException conflict) {
      throw new AttemptException(AttemptError.ATTEMPT_CONFLICT, conflict);
    }

    Map<UUID, AttemptQuestionContent> content = new HashMap<>();
    List<AttemptOrder.ItemRef> refs = new ArrayList<>(assignment.items().size());
    for (AssessmentItem item : assignment.items()) {
      AttemptQuestionContent question =
          snapshots.question(tenant, attempt, item.questionId(), item.questionVersion());
      content.put(item.questionId(), question);
      refs.add(
          new AttemptOrder.ItemRef(
              item.questionId(),
              item.questionVersion(),
              item.points(),
              question.answerItems().stream().map(Option::itemKey).toList(),
              question.type() == QuestionType.MULTIPLE_CHOICE));
    }
    List<AttemptItem> items =
        AttemptOrder.arrange(
            refs, attempt.shuffleQuestions(), attempt.shuffleAnswers(), random.generator());
    try {
      store.insertItems(attempt, items);
    } catch (DataIntegrityViolationException conflict) {
      throw new AttemptException(AttemptError.ATTEMPT_CONFLICT, conflict);
    }
    events.publish(tenant, attempt);
    return new Result(
        snapshots.view(
            attempt,
            assignment.title(),
            assignment.type(),
            items,
            List.of(),
            item -> content.get(item.questionId()),
            clock.instant()),
        true);
  }

  private StartDecision decide(PolicySnapshot snapshot, int used) {
    try {
      return enforcement.start(snapshot, used);
    } catch (AssessmentPolicyException ex) {
      throw switch (ex.error()) {
        case ASSESSMENT_WINDOW_CLOSED -> new StartRejected(AttemptError.ATTEMPT_WINDOW_CLOSED);
        case ATTEMPT_LIMIT_EXCEEDED -> new StartRejected(AttemptError.ATTEMPT_LIMIT_EXCEEDED);
        default -> ex;
      };
    }
  }

  private PolicySnapshot effectivePolicy(StartableAssignment assignment) {
    PolicySnapshot pinned = assignment.policySnapshot();
    AssessmentPolicy policy = pinned.policy();
    Instant opens = assignment.assignmentOpensAt();
    Instant closes = assignment.assignmentClosesAt();
    if (policy.opensAt() != null && policy.opensAt().isAfter(opens)) opens = policy.opensAt();
    if (policy.closesAt() != null && policy.closesAt().isBefore(closes)) closes = policy.closesAt();
    if (!opens.isBefore(closes)) throw new StartRejected(AttemptError.ATTEMPT_WINDOW_CLOSED);
    return new PolicySnapshot(
        pinned.assessmentId(),
        pinned.workspaceId(),
        pinned.version(),
        new AssessmentPolicy(
            policy.durationSeconds(),
            policy.maxAttempts(),
            policy.feedbackReleaseMode(),
            policy.feedbackDetailLevel(),
            policy.shuffleQuestions(),
            policy.shuffleAnswers(),
            opens,
            closes,
            policy.reconnectGraceSeconds(),
            policy.repetition()),
        pinned.createdBy(),
        pinned.createdAt());
  }

  // These policy rejections occur before new writes. Commit an old attempt's expiration.
  static final class StartRejected extends AttemptException {
    StartRejected(AttemptError error) {
      super(error);
    }
  }
}
