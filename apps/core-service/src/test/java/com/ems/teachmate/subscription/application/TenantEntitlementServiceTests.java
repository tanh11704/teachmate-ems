package com.ems.teachmate.subscription.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.subscription.application.port.out.PlanStore;
import com.ems.teachmate.subscription.application.service.*;
import com.ems.teachmate.subscription.domain.exception.*;
import com.ems.teachmate.subscription.domain.model.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class TenantEntitlementServiceTests {
  private final UUID workspace = UUID.randomUUID();
  private final EntitlementResolver resolver = mock(EntitlementResolver.class);
  private final TenantEntitlementService service = new TenantEntitlementService(resolver);

  private void plan(Set<FeatureCode> features, QuotaLimit limit) {
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    for (QuotaCode code : QuotaCode.values()) quotas.put(code, limit);
    when(resolver.resolve(workspace))
        .thenReturn(
            new Entitlement(
                new PlanCode("TEST_PLAN"),
                "Gói thử",
                1,
                Instant.EPOCH,
                EntitlementSource.DEFAULT_PLAN,
                new PlanTerms(features, quotas),
                null));
  }

  @Test
  void featureChecksPlanWithoutRequiringSubscriptionRead() {
    plan(Set.of(FeatureCode.QUESTION_IMPORT), QuotaLimit.of(1));
    service.requireFeature(workspace, FeatureCode.QUESTION_IMPORT);
    assertThatThrownBy(() -> service.requireFeature(workspace, FeatureCode.ASSESSMENT_BLUEPRINT))
        .isInstanceOfSatisfying(
            PlanFeatureNotIncludedException.class,
            e -> {
              assertThat(e.planName()).isEqualTo("Gói thử");
              assertThat(e.feature()).isEqualTo(FeatureCode.ASSESSMENT_BLUEPRINT);
              assertThat(e.getMessage()).contains("chưa bao gồm");
            });
  }

  @Test
  void capacityAllowsBelowLimitRejectsAtAndAboveAndAllowsUnlimited() {
    plan(Set.of(), QuotaLimit.of(2));
    service.requireCapacity(workspace, QuotaCode.CLASSROOMS, 1);
    for (long used : List.of(2L, 3L)) {
      assertThatThrownBy(() -> service.requireCapacity(workspace, QuotaCode.CLASSROOMS, used))
          .isInstanceOfSatisfying(
              PlanQuotaReachedException.class,
              e -> {
                assertThat(e.limit()).isEqualTo(2);
                assertThat(e.used()).isEqualTo(used);
                assertThat(e.quota()).isEqualTo(QuotaCode.CLASSROOMS);
                assertThat(e.planName()).isEqualTo("Gói thử");
              });
    }
    plan(Set.of(), QuotaLimit.unbounded());
    service.requireCapacity(workspace, QuotaCode.CLASSROOMS, Long.MAX_VALUE);
    plan(Set.of(), QuotaLimit.of(0));
    assertThatThrownBy(() -> service.requireCapacity(workspace, QuotaCode.CLASSROOMS, 0))
        .isInstanceOf(PlanQuotaReachedException.class);
  }

  @Test
  void resolutionRejectsNonApplicableWorkspacesAndMissingDefaults() {
    AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
    PlanStore plans = mock(PlanStore.class);
    EntitlementResolver real =
        new EntitlementResolver(
            accounts,
            plans,
            Clock.systemUTC(),
            mock(com.ems.teachmate.subscription.application.port.out.SubscriptionStore.class));
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.ACCOUNT));
    assertThatThrownBy(() -> real.resolve(workspace))
        .isInstanceOf(SubscriptionNotApplicableException.class);
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.PERSONAL));
    assertThatThrownBy(() -> real.resolve(workspace))
        .isInstanceOf(EntitlementUnavailableException.class);
  }

  @Test
  void resolutionUsesActiveSubscriptionAndFallsBackAfterExpiry() {
    AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
    PlanStore plans = mock(PlanStore.class);
    com.ems.teachmate.subscription.application.port.out.SubscriptionStore subscriptions =
        mock(com.ems.teachmate.subscription.application.port.out.SubscriptionStore.class);
    Instant now = Instant.parse("2026-11-24T00:00:00Z");
    UUID planId = UUID.randomUUID();
    Subscription subscription =
        Subscription.restore(
            UUID.randomUUID(),
            workspace,
            SubscriberKind.PERSONAL,
            planId,
            SubscriptionStatus.ACTIVE,
            new SubscriptionTerm(now.minusSeconds(86400), now.plusSeconds(86400)),
            null,
            0);
    Plan paid = mock(Plan.class);
    Plan fallback = mock(Plan.class);
    PlanVersion version = mock(PlanVersion.class);
    Map<QuotaCode, QuotaLimit> quotas = new EnumMap<>(QuotaCode.class);
    for (QuotaCode code : QuotaCode.values()) quotas.put(code, QuotaLimit.unbounded());
    when(version.terms()).thenReturn(new PlanTerms(Set.of(), quotas));
    when(paid.effectiveVersionAt(now)).thenReturn(Optional.of(version));
    when(fallback.effectiveVersionAt(now.plusSeconds(172800))).thenReturn(Optional.of(version));
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.PERSONAL));
    when(subscriptions.findOpenByWorkspace(workspace)).thenReturn(Optional.of(subscription));
    when(plans.findById(planId)).thenReturn(Optional.of(paid));
    when(plans.findDefault(SubscriberKind.PERSONAL)).thenReturn(Optional.of(fallback));
    EntitlementResolver active =
        new EntitlementResolver(
            accounts, plans, Clock.fixed(now, java.time.ZoneOffset.UTC), subscriptions);
    assertThat(active.resolve(workspace).source()).isEqualTo(EntitlementSource.SUBSCRIPTION);
    EntitlementResolver expired =
        new EntitlementResolver(
            accounts,
            plans,
            Clock.fixed(now.plusSeconds(172800), java.time.ZoneOffset.UTC),
            subscriptions);
    Entitlement resolved = expired.resolve(workspace);
    assertThat(resolved.source()).isEqualTo(EntitlementSource.DEFAULT_PLAN);
    assertThat(resolved.subscription().effectiveStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
  }

  @Test
  void usageStatusHasExactEightyPercentBoundaryAndNoStudentMeasurement() {
    assertThat(QuotaUsageStatus.of(QuotaLimit.of(50), 39L)).isEqualTo(QuotaUsageStatus.OK);
    assertThat(QuotaUsageStatus.of(QuotaLimit.of(50), 40L)).isEqualTo(QuotaUsageStatus.NEAR_LIMIT);
    assertThat(QuotaUsageStatus.of(QuotaLimit.of(3), 2L)).isEqualTo(QuotaUsageStatus.OK);
    assertThat(QuotaUsageStatus.of(QuotaLimit.of(3), 3L)).isEqualTo(QuotaUsageStatus.REACHED);
    assertThat(QuotaUsageStatus.of(QuotaLimit.of(50), 50L)).isEqualTo(QuotaUsageStatus.REACHED);
    assertThat(QuotaUsageStatus.of(QuotaLimit.of(0), 0L)).isEqualTo(QuotaUsageStatus.REACHED);
    assertThat(QuotaUsageStatus.of(QuotaLimit.of(50), null)).isEqualTo(QuotaUsageStatus.UNMEASURED);
    assertThat(QuotaUsageStatus.of(QuotaLimit.unbounded(), Long.MAX_VALUE))
        .isEqualTo(QuotaUsageStatus.OK);
  }
}
