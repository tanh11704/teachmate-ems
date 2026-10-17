package com.ems.teachmate.assessment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement.StartDecision;
import com.ems.teachmate.assessment.application.port.out.AssessmentStore;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackMode;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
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
  private final AssessmentStore store = mock(AssessmentStore.class);
  private final MembershipStore memberships = mock(MembershipStore.class);
  private final RbacStore rbac = mock(RbacStore.class);

  private AssessmentPolicy policy(FeedbackMode mode) {
    return new AssessmentPolicy(3600, 2, mode, true, false, OPEN, CLOSE, 60);
  }

  private PolicySnapshot snapshot(AssessmentPolicy policy, int version) {
    return new PolicySnapshot(id, tenant.tenantId(), version, policy, tenant.accountId(), OPEN);
  }

  private AttemptPolicyService runtime(Instant now) {
    return new AttemptPolicyService(Clock.fixed(now, ZoneOffset.UTC));
  }

  private AssessmentConfigurationService service() {
    return new AssessmentConfigurationService(
        store, authorization(), Clock.fixed(OPEN, ZoneOffset.UTC));
  }

  private AssessmentAuthorization authorization() {
    return new AssessmentAuthorization(memberships, rbac);
  }

  private AssessmentQueryService queries() {
    return new AssessmentQueryService(store, authorization());
  }

  private AssessmentPolicyPreviewService previews() {
    return new AssessmentPolicyPreviewService(authorization(), Clock.fixed(OPEN, ZoneOffset.UTC));
  }

  private void allow() {
    when(memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER"))
        .thenReturn(true);
    when(rbac.hasEffectivePermission(eq(tenant.accountId()), eq(tenant.tenantId()), anyString()))
        .thenReturn(true);
  }

  @Test
  void validatesRangesAndWindow() {
    assertThatThrownBy(
            () -> new AssessmentPolicy(0, 1, FeedbackMode.HIDDEN, false, false, OPEN, CLOSE, 0))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () -> new AssessmentPolicy(10, 0, FeedbackMode.HIDDEN, false, false, OPEN, CLOSE, 0))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () -> new AssessmentPolicy(10, 1, FeedbackMode.HIDDEN, false, false, OPEN, OPEN, 0))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () -> new AssessmentPolicy(10, 1, FeedbackMode.HIDDEN, false, false, CLOSE, OPEN, 0))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () -> new AssessmentPolicy(10, 1, FeedbackMode.HIDDEN, false, false, OPEN, CLOSE, -1))
        .isInstanceOf(AssessmentPolicyException.class);
  }

  @Test
  void serverDecidesWindowLimitAndDeadlineFromSnapshot() {
    PolicySnapshot snapshot = snapshot(policy(FeedbackMode.HIDDEN), 3);
    StartDecision started = runtime(OPEN.plusSeconds(5400)).start(snapshot, 1);
    assertThat(started.policyVersion()).isEqualTo(3);
    assertThat(started.startedAt()).isEqualTo(OPEN.plusSeconds(5400));
    assertThat(started.deadline()).isEqualTo(CLOSE);
    assertThat(runtime(OPEN).start(snapshot, 0).deadline()).isEqualTo(OPEN.plusSeconds(3600));
    rejects("ASSESSMENT_WINDOW_CLOSED", () -> runtime(OPEN.minusNanos(1)).start(snapshot, 0));
    rejects("ASSESSMENT_WINDOW_CLOSED", () -> runtime(CLOSE).start(snapshot, 0));
    rejects("ATTEMPT_LIMIT_EXCEEDED", () -> runtime(OPEN).start(snapshot, 2));
    runtime(OPEN.plusSeconds(3600)).submit(snapshot, OPEN);
    rejects(
        "ATTEMPT_DEADLINE_PASSED",
        () -> runtime(OPEN.plusSeconds(3600).plusNanos(1)).submit(snapshot, OPEN));
  }

  @Test
  void reconnectNeverExtendsDeadlineAndUsesServerDisconnectTime() {
    PolicySnapshot snapshot = snapshot(policy(FeedbackMode.HIDDEN), 1);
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
            new AssessmentPolicy(3600, 2, FeedbackMode.HIDDEN, false, false, OPEN, CLOSE, 0), 2);
    rejects("RECONNECT_EXPIRED", () -> runtime(OPEN).reconnect(disabled, OPEN, OPEN));
  }

  @Test
  void feedbackRequiresSubmissionAndConfiguredReleaseTime() {
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () -> runtime(CLOSE).feedback(snapshot(policy(FeedbackMode.HIDDEN), 1), OPEN));
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () -> runtime(CLOSE).feedback(snapshot(policy(FeedbackMode.AFTER_SUBMIT), 1), null));
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () ->
            runtime(OPEN)
                .feedback(snapshot(policy(FeedbackMode.AFTER_SUBMIT), 1), OPEN.plusSeconds(1)));
    runtime(OPEN).feedback(snapshot(policy(FeedbackMode.AFTER_SUBMIT), 1), OPEN);
    rejects(
        "FEEDBACK_NOT_AVAILABLE",
        () ->
            runtime(CLOSE.minusNanos(1))
                .feedback(snapshot(policy(FeedbackMode.AFTER_WINDOW), 1), OPEN));
    runtime(CLOSE).feedback(snapshot(policy(FeedbackMode.AFTER_WINDOW), 1), OPEN);
  }

  @Test
  void oldSnapshotRemainsAuthoritativeAfterConfigurationChanges() {
    PolicySnapshot original = snapshot(policy(FeedbackMode.HIDDEN), 1);
    PolicySnapshot revised =
        snapshot(
            new AssessmentPolicy(60, 1, FeedbackMode.AFTER_SUBMIT, false, true, OPEN, CLOSE, 0), 2);
    runtime(OPEN.plusSeconds(120)).submit(original, OPEN);
    rejects("ATTEMPT_DEADLINE_PASSED", () -> runtime(OPEN.plusSeconds(120)).submit(revised, OPEN));
    rejects("FEEDBACK_NOT_AVAILABLE", () -> runtime(CLOSE).feedback(original, OPEN));
  }

  @Test
  void appendsVersionAndReplaysIdenticalPutWithoutAnotherWrite() {
    allow();
    Assessment original =
        new Assessment(id, tenant.tenantId(), "Đề Toán", snapshot(policy(FeedbackMode.HIDDEN), 1));
    when(store.findForUpdate(tenant, id)).thenReturn(Optional.of(original));
    assertThat(service().configure(tenant, id, "Đề Toán", 0, original.policySnapshot().policy()))
        .isEqualTo(original);
    verify(store, never()).update(any(), any());
    verify(store, never()).create(any(), any());
    when(store.update(eq(tenant), any())).thenAnswer(invocation -> invocation.getArgument(1));
    Assessment revised =
        service().configure(tenant, id, "Đề mới", 1, policy(FeedbackMode.AFTER_WINDOW));
    assertThat(revised.policySnapshot().version()).isEqualTo(2);
    assertThat(original.policySnapshot().policy().feedbackMode()).isEqualTo(FeedbackMode.HIDDEN);
    rejects(
        "POLICY_VERSION_CONFLICT",
        () -> service().configure(tenant, id, "Đề khác", 0, policy(FeedbackMode.HIDDEN)));
  }

  @Test
  void deniesSuspendedRoleAndRevokedPermissionBeforeReadingStore() {
    rejects("ASSESSMENT_ACCESS_DENIED", () -> queries().get(tenant, id));
    allow();
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "ASSESSMENT_MANAGE"))
        .thenReturn(false);
    rejects(
        "ASSESSMENT_ACCESS_DENIED",
        () -> service().configure(tenant, id, "Đề", 0, policy(FeedbackMode.HIDDEN)));
    rejects(
        "ASSESSMENT_ACCESS_DENIED", () -> previews().preview(tenant, policy(FeedbackMode.HIDDEN)));
    verifyNoInteractions(store);
  }

  @Test
  void tenantScopedMissingResourcesAreHiddenAndPreviewDoesNotWrite() {
    allow();
    when(store.find(tenant, id)).thenReturn(Optional.empty());
    rejects("ASSESSMENT_NOT_FOUND", () -> queries().get(tenant, id));
    assertThat(previews().preview(tenant, policy(FeedbackMode.HIDDEN)).canStart()).isTrue();
    verify(store, never()).update(any(), any());
    verify(store, never()).create(any(), any());
  }

  private static void rejects(
      String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
    assertThatThrownBy(action)
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.code()).isEqualTo(code));
  }
}
