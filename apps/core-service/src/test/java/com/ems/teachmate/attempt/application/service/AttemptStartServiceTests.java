package com.ems.teachmate.attempt.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility.Eligibility;
import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement;
import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement.StartDecision;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.ExtraTime;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.StartableAssignment;
import com.ems.teachmate.assessment.application.service.AttemptPolicyService;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.attempt.application.port.in.StartAttempt.Result;
import com.ems.teachmate.attempt.application.port.out.AttemptAnswerStore;
import com.ems.teachmate.attempt.application.port.out.AttemptReviewStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.application.port.out.TakerAccess;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptReview;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

class AttemptStartServiceTests {
  private static final Instant NOW = Instant.parse("2026-12-04T09:30:00Z");
  private final UUID workspace = UUID.randomUUID();
  private final UUID assignment = UUID.randomUUID();
  private final UUID assessment = UUID.randomUUID();
  private final UUID publication = UUID.randomUUID();
  private final UUID question = UUID.randomUUID();
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "tm61-unit");
  private final TenantContext sourceTenant =
      new TenantContext(workspace, tenant.accountId(), tenant.correlationId());
  private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  private final TakerAccess access = mock(TakerAccess.class);
  private final AttemptStartSource source = mock(AttemptStartSource.class);
  private final AssignmentEligibility eligibility = mock(AssignmentEligibility.class);
  private final AttemptStore store = mock(AttemptStore.class);
  private final AttemptAnswerStore answers = mock(AttemptAnswerStore.class);
  private final AttemptStartedEvents events = mock(AttemptStartedEvents.class);
  private final QuestionSnapshotUseCase questions = mock(QuestionSnapshotUseCase.class);
  private final AttemptStartService start = service(new AttemptPolicyService(clock));

  @Test
  void deniesBeforeLookingUpTheAssignment() {
    assertFailure(AttemptError.ASSESSMENT_ACCESS_DENIED);
    verifyNoInteractions(source, store, events);
  }

  @Test
  void concealsUnassignedOrIneligibleStudents() {
    when(access.canTake(tenant)).thenReturn(true);
    assertFailure(AttemptError.ASSIGNMENT_NOT_FOUND);
    verifyNoInteractions(store, events);

    prepare(1, 0, NOW, NOW.plusSeconds(600));
    when(eligibility.check(tenant.accountId(), assignment, NOW))
        .thenReturn(
            new Eligibility(
                AssignmentEligibility.Reason.ENROLLMENT_INACTIVE, null, null, null, null, null));
    assertFailure(AttemptError.ASSIGNMENT_NOT_FOUND);
    verify(store, never()).insert(any());
  }

  @Test
  void returnsLiveAttemptWithoutCountingOrWriting() {
    prepare(3, 60, NOW.minusSeconds(60), NOW.plusSeconds(600));
    Attempt active = attempt(NOW.plusSeconds(30), 3);
    when(store.findInProgress(workspace, assignment, tenant.accountId()))
        .thenReturn(Optional.of(active));
    when(store.items(active))
        .thenReturn(List.of(new AttemptItem(1, question, 2, BigDecimal.ONE, List.of())));
    Result result = start.start(tenant, assignment);
    assertThat(result.created()).isFalse();
    assertThat(result.view().attemptId()).isEqualTo(active.id());
    assertThat(result.view().attemptNumber()).isEqualTo(1);
    verify(store, never()).countUsed(workspace, assignment, tenant.accountId());
    verify(store, never()).insert(any());
    verifyNoInteractions(events);
  }

  @Test
  void takesTheLockBeforeExpiringAndCountingAnUnsubmittedAttempt() {
    prepare(1, 60, NOW.minusSeconds(60), NOW.plusSeconds(600));
    Attempt expired = attempt(NOW, 1);
    when(store.findInProgress(workspace, assignment, tenant.accountId()))
        .thenReturn(Optional.of(expired));
    when(store.countUsed(workspace, assignment, tenant.accountId())).thenReturn(1);
    assertFailure(AttemptError.ATTEMPT_LIMIT_EXCEEDED);
    InOrder order = inOrder(store);
    order.verify(store).lockSlot(workspace, assignment, tenant.accountId());
    order.verify(store).markExpired(expired);
    order.verify(store).countUsed(workspace, assignment, tenant.accountId());
    verify(store, never()).insert(any());
    verifyNoInteractions(events);
  }

  @Test
  void enforcesBothEdgesOfTheEffectiveWindow() {
    prepare(2, 60, NOW.plusSeconds(1), NOW.plusSeconds(600));
    assertFailure(AttemptError.ATTEMPT_WINDOW_CLOSED);
    prepare(2, 60, NOW.minusSeconds(60), NOW);
    assertFailure(AttemptError.ATTEMPT_WINDOW_CLOSED);
  }

  @Test
  void windowCapsTheDeadlineAndZeroDurationUsesTheClose() {
    Instant close = NOW.plusSeconds(1800);
    prepare(3, 7200, NOW, close);
    assertThat(start.start(tenant, assignment).view().deadline()).isEqualTo(close);
    prepare(3, 0, NOW, close);
    assertThat(start.start(tenant, assignment).view().deadline()).isEqualTo(close);
    prepare(3, 60, NOW, close);
    assertThat(start.start(tenant, assignment).view().deadline()).isEqualTo(NOW.plusSeconds(60));
  }

  @Test
  void snapshotsTheStudentsRevisionAndAddsTimeAfterCappingTheBaseDeadline() {
    Instant close = NOW.plusSeconds(300);
    UUID revision = UUID.randomUUID();
    prepare(2, 1200, NOW.minusSeconds(60), close);
    when(source.latestExtraTime(workspace, assignment, tenant.accountId()))
        .thenReturn(Optional.of(new ExtraTime(revision, 600)));

    Result result = start.start(tenant, assignment);

    assertThat(result.view().deadline()).isEqualTo(close.plusSeconds(600));
    assertThat(result.view().deadlineExtendedBeyondClose()).isTrue();
    ArgumentCaptor<Attempt> inserted = ArgumentCaptor.forClass(Attempt.class);
    verify(store).insert(inserted.capture());
    assertThat(inserted.getValue().accommodationRevisionId()).isEqualTo(revision);
    assertThat(inserted.getValue().extraTimeSeconds()).isEqualTo(600);
    verify(events).publish(tenant, inserted.getValue());
  }

  @Test
  void usesThePolicyDecisionAndPublishesOnlyAfterTheSnapshotIsWritten() {
    prepare(3, 60, NOW, NOW.plusSeconds(600));
    AttemptPolicyEnforcement decision = mock(AttemptPolicyEnforcement.class);
    when(decision.start(any(), eq(0)))
        .thenReturn(new StartDecision(7, NOW.plusNanos(999), NOW.plusSeconds(60).plusNanos(999)));
    Result result = service(decision).start(tenant, assignment);
    assertThat(result.created()).isTrue();
    ArgumentCaptor<Attempt> captured = ArgumentCaptor.forClass(Attempt.class);
    InOrder order = inOrder(store, events);
    order.verify(store).insert(captured.capture());
    Attempt attempt = captured.getValue();
    order.verify(store).insertItems(eq(attempt), any());
    order.verify(events).publish(tenant, attempt);
    assertThat(attempt.policyVersion()).isEqualTo(7);
    assertThat(attempt.startedAt()).isEqualTo(NOW);
    assertThat(attempt.deadline()).isEqualTo(NOW.plusSeconds(60));
    verify(questions).contentForAttempt(sourceTenant, publication, attempt.id(), question);
  }

  @Test
  void translatesAUniqueViolationWithoutReadingOrPublishingAgain() {
    prepare(1, 0, NOW, NOW.plusSeconds(600));
    doThrow(new DuplicateKeyException("attempt_single_in_progress")).when(store).insert(any());
    assertFailure(AttemptError.ATTEMPT_CONFLICT);
    verifyNoInteractions(questions, events);
  }

  @Test
  void mapsASnapshotCheckViolationToConflictBeforeReadingContent() {
    prepare(1, 0, NOW, NOW.plusSeconds(600));
    doThrow(new DataIntegrityViolationException("attempt_number <= max_attempts"))
        .when(store)
        .insert(any());
    assertFailure(AttemptError.ATTEMPT_CONFLICT);
    verifyNoInteractions(questions, events);
  }

  @Test
  void mapsAnItemConstraintViolationToConflictWithoutPublishing() {
    prepare(1, 0, NOW, NOW.plusSeconds(600));
    doThrow(new DuplicateKeyException("attempt_items_pkey")).when(store).insertItems(any(), any());
    assertFailure(AttemptError.ATTEMPT_CONFLICT);
    verifyNoInteractions(events);
  }

  private void assertFailure(AttemptError expected) {
    assertThatThrownBy(() -> start.start(tenant, assignment))
        .isInstanceOfSatisfying(
            AttemptException.class, ex -> assertThat(ex.error()).isEqualTo(expected));
  }

  private void prepare(int max, int duration, Instant opens, Instant closes) {
    when(access.canTake(tenant)).thenReturn(true);
    AssessmentPolicy policy =
        new AssessmentPolicy(
            duration,
            max,
            FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
            FeedbackDetailLevel.SCORE_ONLY,
            true,
            true,
            NOW.minusSeconds(7200),
            NOW.plusSeconds(9000),
            0,
            RepetitionPolicy.allowRepeat());
    PolicySnapshot pinned =
        new PolicySnapshot(
            assessment, workspace, 3, policy, UUID.randomUUID(), NOW.minusSeconds(7200));
    when(source.load(tenant.accountId(), assignment))
        .thenReturn(
            Optional.of(
                new StartableAssignment(
                    workspace,
                    assignment,
                    assessment,
                    publication,
                    2,
                    "Đề",
                    AssessmentType.QUIZ,
                    opens,
                    closes,
                    pinned,
                    List.of(new AssessmentItem(question, 2, BigDecimal.ONE)))));
    when(eligibility.check(tenant.accountId(), assignment, NOW))
        .thenReturn(
            new Eligibility(
                AssignmentEligibility.Reason.ELIGIBLE,
                workspace,
                publication,
                opens,
                closes,
                AssignmentEligibility.Window.OPEN));
    when(questions.contentForAttempt(eq(sourceTenant), eq(publication), any(), eq(question)))
        .thenReturn(
            new AttemptQuestionContent(
                question, 2, "Nội dung", QuestionType.ESSAY, List.of(), null, 60));
  }

  private Attempt attempt(Instant deadline, int max) {
    return new Attempt(
        UUID.randomUUID(),
        workspace,
        assignment,
        assessment,
        publication,
        3,
        2,
        tenant.accountId(),
        1,
        max,
        AttemptStatus.IN_PROGRESS,
        NOW.minusSeconds(30),
        deadline,
        NOW.minusSeconds(60),
        NOW.plusSeconds(600),
        Math.toIntExact(Duration.between(NOW.minusSeconds(30), deadline).getSeconds()),
        true,
        true,
        null,
        0);
  }

  private AttemptStartService service(AttemptPolicyEnforcement policy) {
    AttemptReviewStore reviews = mock(AttemptReviewStore.class);
    when(reviews.find(any())).thenReturn(new AttemptReview(false, List.of()));
    return new AttemptStartService(
        access,
        source,
        eligibility,
        store,
        answers,
        policy,
        new AttemptSnapshotReader(questions, reviews, mock(AttemptSubmissionStore.class)),
        () -> new Random(1),
        events,
        clock,
        studentId -> true);
  }
}
