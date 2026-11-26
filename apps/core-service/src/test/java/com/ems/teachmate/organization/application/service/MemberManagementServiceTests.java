package com.ems.teachmate.organization.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.service.AuditTrailRecorderService;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.classroom.application.port.in.ClassroomCollaboratorUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.organization.application.command.ChangeMemberRoleCommand;
import com.ems.teachmate.organization.application.command.ChangeMemberStatusCommand;
import com.ems.teachmate.organization.application.port.out.MembershipChangeStore;
import com.ems.teachmate.organization.application.port.out.OrganizationStore;
import com.ems.teachmate.organization.domain.exception.LastOwnerRequiredException;
import com.ems.teachmate.organization.domain.exception.MemberAlreadyExistsException;
import com.ems.teachmate.organization.domain.exception.MemberChangeNotAllowedException;
import com.ems.teachmate.organization.domain.exception.MemberNotFoundException;
import com.ems.teachmate.organization.domain.exception.MemberStateConflictException;
import com.ems.teachmate.organization.domain.exception.OrganizationNotFoundException;
import com.ems.teachmate.organization.domain.model.MembershipChange;
import com.ems.teachmate.organization.domain.model.MembershipChangeType;
import com.ems.teachmate.organization.domain.model.Organization;
import com.ems.teachmate.subscription.application.port.in.TenantEntitlementUseCase;
import com.ems.teachmate.subscription.domain.exception.PlanQuotaReachedException;
import com.ems.teachmate.subscription.domain.model.QuotaCode;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class MemberManagementServiceTests {
  private final AuditEntryStore audit = mock(AuditEntryStore.class);
  private final MembershipStore memberships = mock(MembershipStore.class);
  private final MembershipChangeStore changes = mock(MembershipChangeStore.class);
  private final AccountStore accounts = mock(AccountStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final OrganizationStore organizations = mock(OrganizationStore.class);
  private final TenantEntitlementUseCase entitlements = mock(TenantEntitlementUseCase.class);
  private final ClassroomCollaboratorUseCase collaborators =
      mock(ClassroomCollaboratorUseCase.class);
  private final Clock clock = mock(Clock.class);
  private final MemberManagementService service =
      new MemberManagementService(
          memberships,
          changes,
          accounts,
          rbac,
          organizations,
          entitlements,
          collaborators,
          clock,
          new AuditTrailRecorderService(audit, () -> "test-correlation"));
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "member-test");
  private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
  private final UUID targetAccount = UUID.randomUUID();
  private Membership target;

  @BeforeEach
  void setup() {
    when(clock.instant()).thenAnswer(invocation -> Instant.now());
    when(organizations.findById(tenant.tenantId()))
        .thenReturn(
            Optional.of(
                new Organization(
                    tenant.tenantId(),
                    "Test",
                    "test",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    now,
                    now)));
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "MEMBERSHIP_MANAGE"))
        .thenReturn(true);
    when(memberships.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(accounts.findById(targetAccount))
        .thenReturn(
            Optional.of(
                new Account(
                    targetAccount,
                    "teacher@example.test",
                    "Teacher",
                    null,
                    null,
                    null,
                    AccountStatus.ACTIVE,
                    now,
                    now,
                    now)));
    target("TEACHER", MembershipStatus.ACTIVE);
  }

  private void target(String role, MembershipStatus status) {
    target = new Membership(UUID.randomUUID(), targetAccount, tenant.tenantId(), role, status, now);
    when(memberships.findByIdAndWorkspaceIdForUpdate(target.id(), tenant.tenantId()))
        .thenReturn(Optional.of(target));
  }

  private void owner() {
    when(memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_OWNER"))
        .thenReturn(true);
  }

  private void role(String role) {
    service.changeRole(new ChangeMemberRoleCommand(tenant, target.id(), role, "  Phân công mới  "));
  }

  private void status(MembershipStatus status) {
    service.changeStatus(
        new ChangeMemberStatusCommand(tenant, target.id(), status, "  Tạm nghỉ  "));
  }

  @Test
  void promotionCannotExceedStaffSeats() {
    target("REVIEWER", MembershipStatus.ACTIVE);
    rejectNewSeat();
    assertThatThrownBy(() -> role("TEACHER")).isInstanceOf(PlanQuotaReachedException.class);
    verify(memberships, never()).save(any());
    verifyNoInteractions(changes);
  }

  @Test
  void reactivationCannotExceedStaffSeats() {
    target("TEACHER", MembershipStatus.SUSPENDED);
    rejectNewSeat();
    assertThatThrownBy(() -> status(MembershipStatus.ACTIVE))
        .isInstanceOf(PlanQuotaReachedException.class);
    verify(memberships, never()).save(any());
    verifyNoInteractions(changes);
  }

  @Test
  void existingStaffAccountDoesNotConsumeAnotherSeatOnPromotionOrReactivation() {
    when(memberships.hasActiveStaff(targetAccount, tenant.tenantId())).thenReturn(true);
    target("REVIEWER", MembershipStatus.ACTIVE);
    role("TEACHER");
    target("TEACHER", MembershipStatus.SUSPENDED);
    status(MembershipStatus.ACTIVE);
    verifyNoInteractions(entitlements);
    verify(changes, times(2)).append(any());
  }

  private void rejectNewSeat() {
    when(memberships.countActiveStaff(tenant.tenantId())).thenReturn(1L);
    doThrow(new PlanQuotaReachedException("Test", QuotaCode.TEACHER_SEATS, 1, 1))
        .when(entitlements)
        .requireCapacity(tenant.tenantId(), QuotaCode.TEACHER_SEATS, 1L);
  }

  @Test
  void managerChangesTeacherRoleWithAppendOnlyHistory() {
    role("REVIEWER");
    ArgumentCaptor<MembershipChange> captor = ArgumentCaptor.forClass(MembershipChange.class);
    verify(changes).append(captor.capture());
    ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
    InOrder order = inOrder(changes, audit);
    order.verify(changes).append(any());
    order.verify(audit).append(entry.capture());
    MembershipChange change = captor.getValue();
    assertTrail(
        entry.getValue(),
        change,
        target.id(),
        "ROLE_CHANGED",
        "Phân công mới",
        Map.of("role", "TEACHER", "status", "ACTIVE"),
        Map.of("role", "REVIEWER", "status", "ACTIVE"));
    assertThat(change.actorAccountId()).isEqualTo(tenant.accountId());
    assertThat(change.workspaceId()).isEqualTo(tenant.tenantId());
    assertThat(change.reason()).isEqualTo("Phân công mới");
    assertThat(change.previousRole()).isEqualTo("TEACHER");
    assertThat(change.newRole()).isEqualTo("REVIEWER");
    assertThat(change.changeType()).isEqualTo(MembershipChangeType.ROLE_CHANGED);
    assertThat(change.changedAt()).isBetween(now, Instant.now());
  }

  private void assertTrail(
      AuditEntry actual,
      MembershipChange legacy,
      UUID id,
      String action,
      String reason,
      Map<String, Object> before,
      Map<String, Object> after) {
    assertThat(actual)
        .usingRecursiveComparison()
        .ignoringFields("id")
        .isEqualTo(
            new AuditEntry(
                UUID.randomUUID(),
                legacy.changedAt(),
                AuditSource.MEMBERSHIP,
                new AuditAction(action),
                tenant.accountId(),
                tenant.tenantId(),
                AuditTarget.of("MEMBERSHIP", id),
                "test-correlation",
                reason,
                before,
                after));
  }

  @Test
  void statusChangesAuditBothTransitions() {
    UUID suspendedId = target.id();
    status(MembershipStatus.SUSPENDED);
    target("TEACHER", MembershipStatus.SUSPENDED);
    status(MembershipStatus.ACTIVE);
    ArgumentCaptor<MembershipChange> captor = ArgumentCaptor.forClass(MembershipChange.class);
    verify(changes, times(2)).append(captor.capture());
    assertThat(captor.getAllValues())
        .extracting(MembershipChange::changeType)
        .containsExactly(MembershipChangeType.SUSPENDED, MembershipChangeType.REACTIVATED);
    ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
    InOrder order = inOrder(changes, audit);
    for (int i = 0; i < 2; i++) {
      order.verify(changes).append(any());
      order.verify(audit).append(entry.capture());
    }
    Map<String, Object> active = Map.of("role", "TEACHER", "status", "ACTIVE");
    Map<String, Object> suspended = Map.of("role", "TEACHER", "status", "SUSPENDED");
    assertTrail(
        entry.getAllValues().get(0),
        captor.getAllValues().get(0),
        suspendedId,
        "SUSPENDED",
        "  Tạm nghỉ  ",
        active,
        suspended);
    assertTrail(
        entry.getAllValues().get(1),
        captor.getAllValues().get(1),
        target.id(),
        "REACTIVATED",
        "  Tạm nghỉ  ",
        suspended,
        active);
  }

  @ParameterizedTest
  @ValueSource(strings = {"ORG_MANAGER", "ORG_OWNER", "STUDENT", "PARENT", "SYSTEM_ADMIN"})
  void managerCannotAssignPrivilegedOrUnmanagedRoles(String role) {
    assertThatThrownBy(() -> role(role)).isInstanceOf(MemberChangeNotAllowedException.class);
    verifyNoInteractions(changes);
  }

  @ParameterizedTest
  @ValueSource(strings = {"ORG_MANAGER", "ORG_OWNER", "STUDENT", "PARENT", "SYSTEM_ADMIN"})
  void managerCannotTouchPrivilegedOrUnmanagedMembers(String role) {
    target(role, MembershipStatus.ACTIVE);
    assertThatThrownBy(() -> status(MembershipStatus.SUSPENDED))
        .isInstanceOf(MemberChangeNotAllowedException.class);
  }

  @Test
  void ownerCannotAssignOwnership() {
    owner();
    assertThatThrownBy(() -> role("ORG_OWNER")).isInstanceOf(MemberChangeNotAllowedException.class);
  }

  @Test
  void cannotChangeAnyOwnMembership() {
    target =
        new Membership(
            target.id(),
            tenant.accountId(),
            tenant.tenantId(),
            "TEACHER",
            MembershipStatus.ACTIVE,
            now);
    when(memberships.findByIdAndWorkspaceIdForUpdate(target.id(), tenant.tenantId()))
        .thenReturn(Optional.of(target));
    assertThatThrownBy(() -> role("REVIEWER")).isInstanceOf(MemberChangeNotAllowedException.class);
    assertThatThrownBy(() -> status(MembershipStatus.SUSPENDED))
        .isInstanceOf(MemberChangeNotAllowedException.class);
  }

  @Test
  void lastOwnerCannotBeSuspendedOrDemoted() {
    owner();
    target("ORG_OWNER", MembershipStatus.ACTIVE);
    when(memberships.lockActiveByWorkspaceIdAndRole(tenant.tenantId(), "ORG_OWNER"))
        .thenReturn(List.of(target));
    assertThatThrownBy(() -> role("TEACHER")).isInstanceOf(LastOwnerRequiredException.class);
    assertThatThrownBy(() -> status(MembershipStatus.SUSPENDED))
        .isInstanceOf(LastOwnerRequiredException.class);
    verifyNoInteractions(changes);
  }

  @Test
  void ownerCanDemoteAndSuspendAnotherOwnerWhenTwoRemain() {
    owner();
    target("ORG_OWNER", MembershipStatus.ACTIVE);
    Membership actor =
        new Membership(
            UUID.randomUUID(),
            tenant.accountId(),
            tenant.tenantId(),
            "ORG_OWNER",
            MembershipStatus.ACTIVE,
            now);
    when(memberships.lockActiveByWorkspaceIdAndRole(tenant.tenantId(), "ORG_OWNER"))
        .thenReturn(List.of(actor, target));
    role("TEACHER");
    status(MembershipStatus.SUSPENDED);
    verify(changes, times(2)).append(any());
    org.mockito.InOrder order = inOrder(memberships);
    order.verify(memberships).lockActiveByWorkspaceIdAndRole(tenant.tenantId(), "ORG_OWNER");
    order.verify(memberships).findByIdAndWorkspaceIdForUpdate(target.id(), tenant.tenantId());
  }

  @Test
  void suspendedOrDepartedMembershipCannotUseInvalidTransition() {
    target("TEACHER", MembershipStatus.SUSPENDED);
    assertThatThrownBy(() -> status(MembershipStatus.SUSPENDED))
        .isInstanceOf(MemberStateConflictException.class);
    assertThatThrownBy(() -> role("REVIEWER")).isInstanceOf(MemberStateConflictException.class);
    target("TEACHER", MembershipStatus.LEFT);
    assertThatThrownBy(() -> status(MembershipStatus.ACTIVE))
        .isInstanceOf(MemberStateConflictException.class);
    target("TEACHER", MembershipStatus.INVITED);
    assertThatThrownBy(() -> status(MembershipStatus.ACTIVE))
        .isInstanceOf(MemberStateConflictException.class);
  }

  @Test
  void sameRoleIsAConflict() {
    assertThatThrownBy(() -> role("TEACHER")).isInstanceOf(MemberStateConflictException.class);
    verifyNoInteractions(audit);
  }

  @Test
  void duplicateRoleIsAConflictEvenForInactiveRow() {
    when(memberships.existsByAccountIdAndWorkspaceIdAndRole(
            targetAccount, tenant.tenantId(), "REVIEWER"))
        .thenReturn(true);
    assertThatThrownBy(() -> role("REVIEWER")).isInstanceOf(MemberAlreadyExistsException.class);
  }

  @Test
  void concurrentRoleCollisionIsAConflictWithoutHistory() {
    when(memberships.save(any()))
        .thenThrow(
            new com.ems.teachmate.identity.domain.exception.MembershipRoleConflictException());
    assertThatThrownBy(() -> role("REVIEWER")).isInstanceOf(MemberAlreadyExistsException.class);
    verifyNoInteractions(changes);
  }

  @Test
  void foreignMembershipIsNotFound() {
    when(memberships.findByIdAndWorkspaceIdForUpdate(target.id(), tenant.tenantId()))
        .thenReturn(Optional.empty());
    assertThatThrownBy(() -> role("REVIEWER")).isInstanceOf(MemberNotFoundException.class);
  }

  @Test
  void actorWithoutPermissionCannotChangeMembers() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "MEMBERSHIP_MANAGE"))
        .thenReturn(false);
    assertThatThrownBy(() -> role("REVIEWER")).isInstanceOf(MemberChangeNotAllowedException.class);
    verifyNoInteractions(changes);
  }

  @Test
  void actorPermissionIsRecheckedAfterWaitingForLocks() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "MEMBERSHIP_MANAGE"))
        .thenReturn(true, false);
    assertThatThrownBy(() -> status(MembershipStatus.SUSPENDED))
        .isInstanceOf(MemberChangeNotAllowedException.class);
    verify(memberships, never()).save(any());
  }

  @Test
  void personalWorkspaceIsRejectedBeforePermissionCheck() {
    when(organizations.findById(tenant.tenantId())).thenReturn(Optional.empty());
    assertThatThrownBy(() -> role("REVIEWER")).isInstanceOf(OrganizationNotFoundException.class);
    verifyNoInteractions(rbac);
  }

  @Test
  void endingTeacherRoleRevokesMemberGrantsWithCurrentActorAndMicrosecondClock() {
    Instant changed = Instant.parse("2026-11-26T00:00:00.123456789Z");
    when(clock.instant()).thenReturn(changed);
    role("REVIEWER");
    verify(collaborators)
        .revokeAllForMember(
            tenant.tenantId(),
            targetAccount,
            tenant.accountId(),
            changed.truncatedTo(ChronoUnit.MICROS));
    verifyNoMoreInteractions(collaborators);
  }

  @Test
  void suspensionAndReactivationPreserveClassroomGrants() {
    status(MembershipStatus.SUSPENDED);
    target("TEACHER", MembershipStatus.SUSPENDED);
    status(MembershipStatus.ACTIVE);
    verifyNoInteractions(collaborators);
  }

  @Test
  void assigningTeacherRoleDoesNotReviveOrRevokeClassroomGrants() {
    target("REVIEWER", MembershipStatus.ACTIVE);
    role("TEACHER");
    verifyNoInteractions(collaborators);
  }
}
