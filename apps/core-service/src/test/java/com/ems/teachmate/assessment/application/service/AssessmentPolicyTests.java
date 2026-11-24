package com.ems.teachmate.assessment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement.StartDecision;
import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy.Outcome;
import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy.Result;
import com.ems.teachmate.assessment.application.port.out.AssessmentReader;
import com.ems.teachmate.assessment.application.port.out.AssessmentWriter;
import com.ems.teachmate.assessment.application.port.out.WorkspacePermissions;
import com.ems.teachmate.assessment.application.query.PolicyPreview;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssessmentPolicyTests {
  private static final Instant OPEN = Instant.parse("2026-10-17T01:00:00Z");
  private static final Instant CLOSE = OPEN.plusSeconds(7200);
  private final UUID id = UUID.randomUUID();
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "policy-test");
  private final AssessmentReader reader = mock(AssessmentReader.class);
  private final AssessmentWriter store = mock(AssessmentWriter.class);
  private final WorkspacePermissions permissions = mock(WorkspacePermissions.class);

  private AssessmentPolicy policy(FeedbackReleaseMode mode) {
    return policy(mode, FeedbackDetailLevel.SCORE_AND_CORRECTNESS, 2, 3600, OPEN, CLOSE);
  }

  private AssessmentPolicy policy(
      FeedbackReleaseMode mode,
      FeedbackDetailLevel detail,
      int attempts,
      int duration,
      Instant opensAt,
      Instant closesAt) {
    return new AssessmentPolicy(
        duration,
        attempts,
        mode,
        detail,
        true,
        false,
        opensAt,
        closesAt,
        60,
        com.ems.teachmate.assessment.domain.model.RepetitionPolicy.allowRepeat());
  }

  private PolicySnapshot snapshot(AssessmentPolicy policy, int version) {
    return new PolicySnapshot(id, tenant.tenantId(), version, policy, tenant.accountId(), OPEN);
  }

  private AttemptPolicyService runtime(Instant now) {
    return new AttemptPolicyService(Clock.fixed(now, ZoneOffset.UTC));
  }

  private AssessmentConfigurationService service() {
    return new AssessmentConfigurationService(
        store, new AssessmentAuthorization(permissions), Clock.fixed(OPEN, ZoneOffset.UTC));
  }

  private AssessmentQueryService queries() {
    return new AssessmentQueryService(reader, new AssessmentAuthorization(permissions));
  }

  private AssessmentPolicyPreviewService previews(Instant now) {
    return new AssessmentPolicyPreviewService(
        new AssessmentAuthorization(permissions), Clock.fixed(now, ZoneOffset.UTC));
  }

  private void allow() {
    when(permissions.has(eq(tenant), anyString())).thenReturn(true);
  }

  @Test
  void validatesRangesAndWindowWithFieldSpecificMessages() {
    assertThatThrownBy(
            () ->
                policy(
                    FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
                    FeedbackDetailLevel.SCORE_ONLY,
                    1,
                    -1,
                    OPEN,
                    CLOSE))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.field()).isEqualTo("durationSeconds"));
    assertThatThrownBy(
            () ->
                policy(
                    FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
                    FeedbackDetailLevel.SCORE_ONLY,
                    0,
                    10,
                    OPEN,
                    CLOSE))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () ->
                policy(
                    FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
                    FeedbackDetailLevel.SCORE_ONLY,
                    1,
                    10,
                    OPEN,
                    OPEN))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.field()).isEqualTo("closesAt"));
    assertThatThrownBy(
            () ->
                new AssessmentPolicy(
                    10,
                    1,
                    FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
                    null,
                    false,
                    false,
                    OPEN,
                    CLOSE,
                    0,
                    com.ems.teachmate.assessment.domain.model.RepetitionPolicy.allowRepeat()))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.field()).isEqualTo("feedbackDetailLevel"));
  }

  @Test
  void serverDecidesWindowLimitAndDeadlineFromSnapshot() {
    PolicySnapshot snapshot = snapshot(policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE), 3);
    StartDecision started = runtime(OPEN.plusSeconds(5400)).start(snapshot, 1);
    assertThat(started.policyVersion()).isEqualTo(3);
    assertThat(started.startedAt()).isEqualTo(OPEN.plusSeconds(5400));
    assertThat(started.deadline()).isEqualTo(CLOSE);
    assertThat(runtime(OPEN).start(snapshot, 0).deadline()).isEqualTo(OPEN.plusSeconds(3600));
    rejects("ASSESSMENT_WINDOW_CLOSED", () -> runtime(OPEN.minusNanos(1)).start(snapshot, 0));
    rejects("ASSESSMENT_WINDOW_CLOSED", () -> runtime(CLOSE).start(snapshot, 0));
    rejects("ATTEMPT_LIMIT_EXCEEDED", () -> runtime(OPEN).start(snapshot, 2));
  }

  @Test
  void submissionUsesServerReceivedTimeInclusiveOfDeadline() {
    PolicySnapshot snapshot = snapshot(policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE), 1);
    Instant deadline = OPEN.plusSeconds(3600);
    // The service clock is irrelevant: only the boundary-captured receivedAt decides.
    AttemptPolicyService lateClock = runtime(CLOSE.plusSeconds(600));
    lateClock.submit(snapshot, OPEN, deadline.minusMillis(200));
    lateClock.submit(snapshot, OPEN, deadline);
    rejects(
        "ATTEMPT_DEADLINE_PASSED", () -> lateClock.submit(snapshot, OPEN, deadline.plusMillis(1)));
    rejects(
        "ATTEMPT_DEADLINE_PASSED", () -> lateClock.submit(snapshot, OPEN, OPEN.minusSeconds(1)));
  }

  @Test
  void reconnectNeverExtendsDeadlineAndUsesServerDisconnectTime() {
    PolicySnapshot snapshot = snapshot(policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE), 1);
    runtime(OPEN.plusSeconds(120)).reconnect(snapshot, OPEN, OPEN.plusSeconds(60));
    rejects(
        "RECONNECT_EXPIRED",
        () -> runtime(OPEN.plusSeconds(121)).reconnect(snapshot, OPEN, OPEN.plusSeconds(60)));
    rejects(
        "RECONNECT_EXPIRED",
        () -> runtime(OPEN.plusSeconds(20)).reconnect(snapshot, OPEN, OPEN.plusSeconds(21)));
    rejects(
        "ATTEMPT_DEADLINE_PASSED",
        () -> runtime(OPEN.plusSeconds(3601)).reconnect(snapshot, OPEN, OPEN.plusSeconds(3599)));
    PolicySnapshot disabled =
        snapshot(
            new AssessmentPolicy(
                3600,
                2,
                FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
                FeedbackDetailLevel.SCORE_ONLY,
                false,
                false,
                OPEN,
                CLOSE,
                0,
                com.ems.teachmate.assessment.domain.model.RepetitionPolicy.allowRepeat()),
            2);
    rejects("RECONNECT_EXPIRED", () -> runtime(OPEN).reconnect(disabled, OPEN, OPEN));
  }

  @Test
  void feedbackRequiresFinalSubmissionGradingAndConfiguredRelease() {
    FeedbackFacts graded = new FeedbackFacts(OPEN, OPEN, null);
    PolicySnapshot afterWindow = snapshot(policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE), 1);
    rejects(
        "FEEDBACK_NOT_AVAILABLE", () -> runtime(CLOSE.minusNanos(1)).feedback(afterWindow, graded));
    assertThat(runtime(CLOSE).feedback(afterWindow, graded))
        .isEqualTo(FeedbackDetailLevel.SCORE_AND_CORRECTNESS);
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () -> runtime(CLOSE).feedback(afterWindow, new FeedbackFacts(OPEN, null, null)));
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () -> runtime(CLOSE).feedback(afterWindow, new FeedbackFacts(null, OPEN, null)));

    PolicySnapshot afterSubmission =
        snapshot(policy(FeedbackReleaseMode.AFTER_FINAL_SUBMISSION), 1);
    runtime(OPEN).feedback(afterSubmission, graded);
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () ->
            runtime(OPEN)
                .feedback(afterSubmission, new FeedbackFacts(OPEN, OPEN.plusSeconds(1), null)));

    PolicySnapshot manual = snapshot(policy(FeedbackReleaseMode.MANUAL_RELEASE), 1);
    rejects("FEEDBACK_NOT_AVAILABLE", () -> runtime(CLOSE).feedback(manual, graded));
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () -> runtime(OPEN).feedback(manual, new FeedbackFacts(OPEN, OPEN, OPEN.plusSeconds(1))));
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () -> runtime(OPEN).feedback(manual, new FeedbackFacts(OPEN, OPEN, OPEN)));
    runtime(CLOSE).feedback(manual, new FeedbackFacts(OPEN, OPEN, OPEN));
  }

  @Test
  void oldSnapshotRemainsAuthoritativeAfterConfigurationChanges() {
    PolicySnapshot original = snapshot(policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE), 1);
    PolicySnapshot revised =
        snapshot(
            policy(
                FeedbackReleaseMode.AFTER_FINAL_SUBMISSION,
                FeedbackDetailLevel.FULL_EXPLANATION,
                1,
                60,
                OPEN,
                CLOSE),
            2);
    runtime(OPEN).submit(original, OPEN, OPEN.plusSeconds(120));
    rejects(
        "ATTEMPT_DEADLINE_PASSED",
        () -> runtime(OPEN).submit(revised, OPEN, OPEN.plusSeconds(120)));
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () -> runtime(OPEN).feedback(original, new FeedbackFacts(OPEN, OPEN, null)));
  }

  @Test
  void createsAppendsAndReplaysWithExplicitOutcome() {
    allow();
    AssessmentPolicy policy = policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE);
    when(store.findForUpdate(tenant, id)).thenReturn(Optional.empty());
    when(store.createIfAbsent(eq(tenant), any())).thenReturn(true);
    Result created = service().configure(tenant, id, "Đề Toán", AssessmentType.QUIZ, 0, policy);
    assertThat(created.outcome()).isEqualTo(Outcome.CREATED);
    assertThat(created.assessment().policySnapshot().version()).isEqualTo(1);

    Assessment original = created.assessment();
    when(store.findForUpdate(tenant, id)).thenReturn(Optional.of(original));
    Result replay = service().configure(tenant, id, "Đề Toán", AssessmentType.QUIZ, 0, policy);
    assertThat(replay.outcome()).isEqualTo(Outcome.UNCHANGED);
    assertThat(replay.assessment()).isEqualTo(original);
    verify(store, never()).update(any(), anyInt(), any());

    Result revised =
        service()
            .configure(
                tenant,
                id,
                "Đề mới",
                AssessmentType.QUIZ,
                1,
                policy(FeedbackReleaseMode.MANUAL_RELEASE));
    assertThat(revised.outcome()).isEqualTo(Outcome.REVISED);
    assertThat(revised.assessment().policySnapshot().version()).isEqualTo(2);
    verify(store).update(tenant, 1, revised.assessment());
    rejects(
        "POLICY_VERSION_CONFLICT",
        () -> service().configure(tenant, id, "Đề khác", AssessmentType.QUIZ, 0, policy));
  }

  @Test
  void changingDraftTypeKeepsPolicyAndOwner() {
    allow();
    AssessmentPolicy policy = policy(FeedbackReleaseMode.MANUAL_RELEASE);
    Assessment original =
        Assessment.draft(
            id, tenant.tenantId(), "Đề", AssessmentType.QUIZ, policy, tenant.accountId(), OPEN);
    when(store.findForUpdate(tenant, id)).thenReturn(Optional.of(original));
    Result result = service().configure(tenant, id, "Đề", AssessmentType.MOCK, 1, policy);
    assertThat(result.outcome()).isEqualTo(Outcome.REVISED);
    assertThat(result.assessment().type()).isEqualTo(AssessmentType.MOCK);
    assertThat(result.assessment().ownerId()).isEqualTo(original.ownerId());
    assertThat(result.assessment().policySnapshot().policy()).isEqualTo(policy);
    verify(store).update(tenant, 1, result.assessment());
    rejects(
        "POLICY_VERSION_CONFLICT",
        () -> service().configure(tenant, id, "Đề", AssessmentType.MOCK, 0, policy));
  }

  @Test
  void unlimitedDurationIsBoundedByWindowAndReconnectDoesNotPauseClock() {
    allow();
    AssessmentPolicy policy =
        new AssessmentPolicy(
            0,
            3,
            FeedbackReleaseMode.AFTER_FINAL_SUBMISSION,
            FeedbackDetailLevel.FULL_EXPLANATION,
            false,
            false,
            OPEN,
            CLOSE,
            300,
            RepetitionPolicy.allowRepeat());
    PolicySnapshot snapshot = snapshot(policy, 1);
    assertThat(runtime(OPEN).start(snapshot, 0).deadline()).isEqualTo(CLOSE);
    assertThat(runtime(OPEN.plusSeconds(600)).start(snapshot, 1).deadline()).isEqualTo(CLOSE);
    runtime(CLOSE).submit(snapshot, OPEN, CLOSE);
    rejects(
        "ATTEMPT_DEADLINE_PASSED", () -> runtime(CLOSE).submit(snapshot, OPEN, CLOSE.plusNanos(1)));
    runtime(CLOSE).reconnect(snapshot, OPEN, CLOSE.minusSeconds(1));
    rejects(
        "ATTEMPT_DEADLINE_PASSED",
        () -> runtime(CLOSE.plusSeconds(1)).reconnect(snapshot, OPEN, CLOSE));
    PolicyPreview preview = previews(OPEN).preview(tenant, policy);
    assertThat(preview.hypotheticalDeadlineAt()).isEqualTo(CLOSE);
    assertThat(preview.latestFullDurationStartAt()).isNull();
    assertThat(preview.warnings()).doesNotContain(PolicyWarning.DURATION_EXCEEDS_WINDOW);
  }

  @Test
  void lostCreateRaceComparesWithWinnerAndHidesForeignIds() {
    allow();
    AssessmentPolicy policy = policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE);
    Assessment winner =
        Assessment.draft(
            id,
            tenant.tenantId(),
            "Đề Toán",
            AssessmentType.QUIZ,
            policy,
            tenant.accountId(),
            OPEN);
    when(store.createIfAbsent(eq(tenant), any())).thenReturn(false);
    when(store.findForUpdate(tenant, id))
        .thenReturn(Optional.empty(), Optional.of(winner), Optional.empty(), Optional.of(winner));
    assertThat(service().configure(tenant, id, "Đề Toán", AssessmentType.QUIZ, 0, policy).outcome())
        .isEqualTo(Outcome.UNCHANGED);
    rejects(
        "POLICY_VERSION_CONFLICT",
        () -> service().configure(tenant, id, "Khác", AssessmentType.QUIZ, 0, policy));

    when(store.findForUpdate(tenant, id)).thenReturn(Optional.empty());
    rejects(
        "ASSESSMENT_NOT_FOUND",
        () -> service().configure(tenant, id, "Đề Toán", AssessmentType.QUIZ, 0, policy));
  }

  @Test
  void previewSimulatesFutureStartAndReportsWarnings() {
    allow();
    AssessmentPolicy policy =
        policy(
            FeedbackReleaseMode.AFTER_FINAL_SUBMISSION,
            FeedbackDetailLevel.FULL_EXPLANATION,
            2,
            9000,
            OPEN,
            CLOSE);
    PolicyPreview future = previews(OPEN.minusSeconds(86400)).preview(tenant, policy);
    assertThat(future.availabilityStatus()).isEqualTo(PolicyAvailability.NOT_OPEN_YET);
    assertThat(future.canStartNow()).isFalse();
    assertThat(future.hypotheticalStartAt()).isEqualTo(OPEN);
    assertThat(future.hypotheticalDeadlineAt()).isEqualTo(CLOSE);
    assertThat(future.latestFullDurationStartAt()).isNull();
    assertThat(future.warnings())
        .containsExactly(
            PolicyWarning.DURATION_EXCEEDS_WINDOW, PolicyWarning.EARLY_FEEDBACK_WITH_RETAKES);

    PolicyPreview open =
        previews(OPEN.plusSeconds(600))
            .preview(tenant, policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE));
    assertThat(open.availabilityStatus()).isEqualTo(PolicyAvailability.OPEN);
    assertThat(open.canStartNow()).isTrue();
    assertThat(open.hypotheticalDeadlineAt()).isEqualTo(OPEN.plusSeconds(4200));
    assertThat(open.latestFullDurationStartAt()).isEqualTo(CLOSE.minusSeconds(3600));
    assertThat(open.warnings()).isEmpty();

    PolicyPreview closed =
        previews(CLOSE).preview(tenant, policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE));
    assertThat(closed.availabilityStatus()).isEqualTo(PolicyAvailability.CLOSED);
    assertThat(closed.hypotheticalStartAt()).isNull();
    assertThat(closed.hypotheticalDeadlineAt()).isNull();
    assertThat(closed.warnings()).containsExactly(PolicyWarning.WINDOW_ALREADY_CLOSED);
    verifyNoInteractions(store, reader);
  }

  @Test
  void repetitionWarningsAreReturnedByBothConfigureAndPreview() {
    allow();
    AssessmentPolicy base = policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE);
    when(store.findForUpdate(tenant, id)).thenReturn(Optional.empty());
    when(store.createIfAbsent(eq(tenant), any())).thenReturn(true);
    for (RepetitionPolicy repetition :
        List.of(
            new RepetitionPolicy(RepetitionPolicy.RepetitionMode.UNSEEN_ONLY, null, null, null),
            new RepetitionPolicy(RepetitionPolicy.RepetitionMode.PREVIOUSLY_INCORRECT, null, 0, 1),
            new RepetitionPolicy(RepetitionPolicy.RepetitionMode.MIXED, 70, 14, 3))) {
      AssessmentPolicy configured =
          new AssessmentPolicy(
              base.durationSeconds(),
              base.maxAttempts(),
              base.feedbackReleaseMode(),
              base.feedbackDetailLevel(),
              base.shuffleQuestions(),
              base.shuffleAnswers(),
              base.opensAt(),
              base.closesAt(),
              base.reconnectGraceSeconds(),
              repetition);
      PolicyWarning expected =
          switch (repetition.mode()) {
            case UNSEEN_ONLY -> PolicyWarning.UNSEEN_ONLY_MAY_REDUCE_COVERAGE;
            case PREVIOUSLY_INCORRECT -> PolicyWarning.PREVIOUSLY_INCORRECT_NEEDS_HISTORY;
            case MIXED -> PolicyWarning.MIXED_RATIO_MAY_REDUCE_COVERAGE;
            case ALLOW_REPEAT -> throw new AssertionError();
          };
      Result result =
          service().configure(tenant, id, "Đề Toán", AssessmentType.QUIZ, 0, configured);
      assertThat(result.warnings()).contains(expected);
      assertThat(result.assessment().policySnapshot().policy().repetition()).isEqualTo(repetition);
      assertThat(previews(OPEN).preview(tenant, configured).warnings()).contains(expected);
    }
  }

  @Test
  void deniesMissingEffectivePermissionBeforeReadingStore() {
    rejects("ASSESSMENT_ACCESS_DENIED", () -> queries().get(tenant, id));
    when(permissions.has(tenant, "ASSESSMENT_READ")).thenReturn(true);
    AssessmentPolicy policy = policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE);
    rejects(
        "ASSESSMENT_ACCESS_DENIED",
        () -> service().configure(tenant, id, "Đề", AssessmentType.QUIZ, 0, policy));
    rejects("ASSESSMENT_ACCESS_DENIED", () -> previews(OPEN).preview(tenant, policy));
    verifyNoInteractions(store, reader);
  }

  @Test
  void tenantScopedMissingResourcesAreHidden() {
    allow();
    when(reader.find(tenant, id)).thenReturn(Optional.empty());
    rejects("ASSESSMENT_NOT_FOUND", () -> queries().get(tenant, id));
  }

  private static void rejects(
      String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
    assertThatThrownBy(action)
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.code()).isEqualTo(code));
  }
}
