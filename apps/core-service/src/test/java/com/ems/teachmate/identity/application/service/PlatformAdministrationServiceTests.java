package com.ems.teachmate.identity.application.service;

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
import static org.mockito.Mockito.when;

import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.service.AuditTrailRecorderService;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.identity.application.command.ChangeAccountLockCommand;
import com.ems.teachmate.identity.application.command.ChangeTenantLockCommand;
import com.ems.teachmate.identity.application.port.out.PlatformAdminActionStore;
import com.ems.teachmate.identity.application.port.out.PlatformAdminStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.application.query.AdminAccountSummary;
import com.ems.teachmate.identity.application.query.AdminTenantSummary;
import com.ems.teachmate.identity.domain.exception.AdminSelfLockException;
import com.ems.teachmate.identity.domain.exception.AdminStateConflictException;
import com.ems.teachmate.identity.domain.exception.InvalidPlatformAdminRequestException;
import com.ems.teachmate.identity.domain.exception.LastPlatformAdminException;
import com.ems.teachmate.identity.domain.exception.PlatformAdminAccessDeniedException;
import com.ems.teachmate.identity.domain.exception.TenantLockNotAllowedException;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.PlatformAdminAction;
import com.ems.teachmate.identity.domain.model.PlatformAdminActionType;
import com.ems.teachmate.identity.domain.model.WorkspaceStatus;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class PlatformAdministrationServiceTests {
  private final AuditEntryStore audit = mock(AuditEntryStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final PlatformAdminStore directory = mock(PlatformAdminStore.class);
  private final PlatformAdminActionStore actions = mock(PlatformAdminActionStore.class);
  private final RefreshTokenStore sessions = mock(RefreshTokenStore.class);
  private final UUID actor = UUID.randomUUID(), target = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-11-23T01:00:00Z");
  private final PlatformAdministrationService service =
      new PlatformAdministrationService(
          rbac,
          directory,
          actions,
          sessions,
          Clock.fixed(now, ZoneOffset.UTC),
          new AuditTrailRecorderService(audit, () -> "test-correlation"));

  @BeforeEach
  void setup() {
    when(rbac.hasPlatformPermission(actor, "SYSTEM_MANAGE")).thenReturn(true);
    when(rbac.lockActivePlatformAdminAccounts()).thenReturn(List.of(actor));
    when(directory.findAccountForUpdate(target))
        .thenReturn(Optional.of(account(AccountStatus.ACTIVE)));
  }

  private AdminAccountSummary account(AccountStatus status) {
    return new AdminAccountSummary(target, "member@example.test", "Mẫu", status, now, 1);
  }

  private ChangeAccountLockCommand command(boolean lock, String reason) {
    return new ChangeAccountLockCommand(actor, target, lock, reason, "unit-test");
  }

  @Test
  void deniesNonPlatformActorOnEveryBoundary() {
    when(rbac.hasPlatformPermission(actor, "SYSTEM_MANAGE")).thenReturn(false);
    assertThatThrownBy(() -> service.searchAccounts(actor, "ab", null, 20))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    assertThatThrownBy(() -> service.searchTenants(actor, "ab", null, null, 20))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    assertThatThrownBy(() -> service.accountScope(actor, target))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    assertThatThrownBy(() -> service.tenantScope(actor, target))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    assertThatThrownBy(() -> service.listActions(actor, null, null, 20, null))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    assertThatThrownBy(() -> service.changeAccountLock(command(true, "Lý do")))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    assertThatThrownBy(
            () ->
                service.changeTenantLock(
                    new ChangeTenantLockCommand(actor, target, true, "Lý do", null)))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    verifyNoInteractions(actions, sessions, audit);
    verify(directory, never()).saveAccountStatus(any(), any(), any(), any());
  }

  @Test
  void forbidsSelfLock() {
    assertThatThrownBy(
            () ->
                service.changeAccountLock(
                    new ChangeAccountLockCommand(actor, actor, true, "Lý do", null)))
        .isInstanceOf(AdminSelfLockException.class);
    verifyNoInteractions(actions, sessions, audit);
  }

  @Test
  void protectsLastAdminWithoutWrites() {
    when(rbac.lockActivePlatformAdminAccounts()).thenReturn(List.of(target));
    assertThatThrownBy(() -> service.changeAccountLock(command(true, "Lý do")))
        .isInstanceOf(LastPlatformAdminException.class);
    verify(directory, never()).saveAccountStatus(any(), any(), any(), any());
    verifyNoInteractions(actions, sessions, audit);
  }

  @Test
  void locksRevokesAndAppendsTrimmedReasonExactlyOnce() {
    service.changeAccountLock(command(true, "  Điều tra sự cố  "));
    verify(sessions).revokeAllForAccount(target, now);
    ArgumentCaptor<PlatformAdminAction> captured =
        ArgumentCaptor.forClass(PlatformAdminAction.class);
    verify(actions).append(captured.capture());
    verify(directory)
        .saveAccountStatus(target, AccountStatus.SUSPENDED, now, captured.getValue().id());
    assertTrail("ACCOUNT_LOCKED", "ACCOUNT", null, "Điều tra sự cố", "ACTIVE", "SUSPENDED");
    assertThat(captured.getValue().reason()).isEqualTo("Điều tra sự cố");
    assertThat(captured.getValue().actionType()).isEqualTo(PlatformAdminActionType.ACCOUNT_LOCKED);
    InOrder order = inOrder(rbac, directory);
    order.verify(rbac).hasPlatformPermission(actor, "SYSTEM_MANAGE");
    order.verify(rbac).lockActivePlatformAdminAccounts();
    order.verify(rbac).hasPlatformPermission(actor, "SYSTEM_MANAGE");
    order.verify(directory).findAccountForUpdate(target);
  }

  @Test
  void rechecksActorAfterWaiting() {
    when(rbac.hasPlatformPermission(actor, "SYSTEM_MANAGE")).thenReturn(true, false);
    assertThatThrownBy(() -> service.changeAccountLock(command(true, "Lý do")))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    verify(directory, never()).findAccountForUpdate(any());
    verifyNoInteractions(actions, sessions, audit);
  }

  @Test
  void rejectsDoubleLockAndNonSuspendedUnlock() {
    assertThatThrownBy(() -> service.changeAccountLock(command(false, "Lý do")))
        .isInstanceOf(AdminStateConflictException.class);
    for (AccountStatus status :
        List.of(
            AccountStatus.SUSPENDED, AccountStatus.PENDING_VERIFICATION, AccountStatus.DISABLED)) {
      when(directory.findAccountForUpdate(target)).thenReturn(Optional.of(account(status)));
      assertThatThrownBy(() -> service.changeAccountLock(command(true, "Lý do")))
          .isInstanceOf(AdminStateConflictException.class);
      if (status != AccountStatus.SUSPENDED)
        assertThatThrownBy(() -> service.changeAccountLock(command(false, "Lý do")))
            .isInstanceOf(AdminStateConflictException.class);
    }
    verifyNoInteractions(actions, sessions, audit);
  }

  @Test
  void unlockDoesNotRestoreSessions() {
    when(directory.findAccountForUpdate(target))
        .thenReturn(Optional.of(account(AccountStatus.SUSPENDED)));
    service.changeAccountLock(command(false, "Lý do"));
    verify(directory).saveAccountStatus(target, AccountStatus.ACTIVE, now, null);
    verifyNoInteractions(sessions);
    assertTrail("ACCOUNT_UNLOCKED", "ACCOUNT", null, "Lý do", "SUSPENDED", "ACTIVE");
  }

  @Test
  void guardedUnlockReversesOnlyTheCurrentLockAction() {
    UUID original = UUID.randomUUID();
    when(directory.findAccountForUpdate(target))
        .thenReturn(Optional.of(account(AccountStatus.SUSPENDED)));
    when(directory.currentLockAction(target)).thenReturn(Optional.of(UUID.randomUUID()));
    ChangeAccountLockCommand command =
        new ChangeAccountLockCommand(actor, target, false, "Đã xem lại", "test", original);
    service.changeAccountLock(command);
    verify(directory, never()).saveAccountStatus(any(), any(), any(), any());
    verifyNoInteractions(sessions, actions, audit);

    when(directory.currentLockAction(target)).thenReturn(Optional.of(original));
    service.changeAccountLock(command);
    verify(directory).saveAccountStatus(target, AccountStatus.ACTIVE, now, null);
    assertTrail("ACCOUNT_UNLOCKED", "ACCOUNT", null, "Đã xem lại", "SUSPENDED", "ACTIVE");
  }

  @Test
  void recordsWorkspaceLock() {
    changeWorkspaceLock(true, WorkspaceStatus.ACTIVE);
    assertTrail("TENANT_LOCKED", "WORKSPACE", target, "Lý do", "ACTIVE", "SUSPENDED");
  }

  @Test
  void recordsWorkspaceUnlock() {
    changeWorkspaceLock(false, WorkspaceStatus.SUSPENDED);
    assertTrail("TENANT_UNLOCKED", "WORKSPACE", target, "Lý do", "SUSPENDED", "ACTIVE");
  }

  @Test
  void propagatesAuditAppendFailure() {
    RuntimeException failure = new RuntimeException("audit write failed");
    doThrow(failure).when(audit).append(any());
    assertThatThrownBy(() -> service.changeAccountLock(command(true, "Lý do"))).isSameAs(failure);
    InOrder order = inOrder(actions, audit);
    order.verify(actions).append(any());
    order.verify(audit).append(any());
  }

  private void changeWorkspaceLock(boolean lock, WorkspaceStatus before) {
    when(directory.findTenantForUpdate(target))
        .thenReturn(
            Optional.of(
                new AdminTenantSummary(
                    target, "Mẫu", "sample", WorkspaceType.ORGANIZATION, before, 1, now)));
    service.changeTenantLock(new ChangeTenantLockCommand(actor, target, lock, "Lý do", null));
  }

  private void assertTrail(
      String action, String type, UUID tenant, String reason, String before, String after) {
    ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
    InOrder order = inOrder(actions, audit);
    order.verify(actions).append(any());
    order.verify(audit).append(entry.capture());
    assertThat(entry.getValue())
        .usingRecursiveComparison()
        .ignoringFields("id")
        .isEqualTo(
            new AuditEntry(
                UUID.randomUUID(),
                now,
                AuditSource.PLATFORM_ADMIN,
                new AuditAction(action),
                actor,
                tenant,
                AuditTarget.of(type, target),
                "test-correlation",
                reason,
                Map.of("status", before),
                Map.of("status", after)));
  }

  @Test
  void rejectsBadReasons() {
    for (String reason : new String[] {null, "", "  ", "x".repeat(501)})
      assertThatThrownBy(() -> service.changeAccountLock(command(true, reason)))
          .isInstanceOf(InvalidPlatformAdminRequestException.class);
    verifyNoInteractions(actions, sessions, audit);
  }

  @Test
  void onlyPersonalAndOrganizationCanChangeStatus() {
    for (WorkspaceType type : WorkspaceType.values()) {
      when(directory.findTenantForUpdate(target))
          .thenReturn(
              Optional.of(
                  new AdminTenantSummary(
                      target, "Mẫu", "sample", type, WorkspaceStatus.ACTIVE, 1, now)));
      ChangeTenantLockCommand command =
          new ChangeTenantLockCommand(actor, target, true, "Lý do", null);
      if (type == WorkspaceType.PERSONAL || type == WorkspaceType.ORGANIZATION)
        service.changeTenantLock(command);
      else {
        assertThatThrownBy(() -> service.changeTenantLock(command))
            .isInstanceOf(TenantLockNotAllowedException.class);
        assertThatThrownBy(
                () ->
                    service.changeTenantLock(
                        new ChangeTenantLockCommand(actor, target, false, "Lý do", null)))
            .isInstanceOf(TenantLockNotAllowedException.class);
      }
    }
    verify(actions, times(2)).append(any());
  }

  @Test
  void validatesDirectoryAndAuditBounds() {
    assertThatThrownBy(() -> service.searchAccounts(actor, "a", null, 20))
        .isInstanceOf(InvalidPlatformAdminRequestException.class);
    assertThatThrownBy(() -> service.searchAccounts(actor, "ab", null, 51))
        .isInstanceOf(InvalidPlatformAdminRequestException.class);
    assertThatThrownBy(() -> service.listActions(actor, null, null, 0, null))
        .isInstanceOf(InvalidPlatformAdminRequestException.class);
    assertThatThrownBy(() -> service.listActions(actor, null, null, 101, null))
        .isInstanceOf(InvalidPlatformAdminRequestException.class);
    service.searchAccounts(actor, null, AccountStatus.ACTIVE, 50);
    verify(directory).searchAccounts("", AccountStatus.ACTIVE, 50);
  }

  @Test
  void checksCurrentPermissionBeforeAnyEmailLookupOrValidation() {
    when(rbac.hasPlatformPermission(actor, "SYSTEM_MANAGE")).thenReturn(true, false, false);
    service.requirePlatformAdmin(actor);
    assertThatThrownBy(() -> service.requirePlatformAdmin(actor))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    assertThatThrownBy(() -> service.accountEmails(actor, List.of()))
        .isInstanceOf(PlatformAdminAccessDeniedException.class);
    verify(rbac, times(3)).hasPlatformPermission(actor, "SYSTEM_MANAGE");
    verifyNoInteractions(directory);
  }

  @Test
  void skipsStoreForEmptyAndOversizeEmailLookups() {
    assertThat(service.accountEmails(actor, List.of())).isEmpty();
    List<UUID> ids = IntStream.range(0, 101).mapToObj(i -> new UUID(0, i)).toList();
    assertThatThrownBy(() -> service.accountEmails(actor, ids))
        .isInstanceOfSatisfying(
            InvalidPlatformAdminRequestException.class,
            error -> assertThat(error.field()).isEqualTo("/accountIds"));
    verifyNoInteractions(directory);
  }

  @Test
  void deduplicatesIdsAndReturnsStoreEmails() {
    UUID missing = UUID.randomUUID();
    Map<UUID, String> emails = Map.of(target, "actor@example.test");
    when(directory.accountEmails(Set.of(target, missing))).thenReturn(emails);
    assertThat(service.accountEmails(actor, List.of(target, missing, target))).isEqualTo(emails);
    InOrder order = inOrder(rbac, directory);
    order.verify(rbac).hasPlatformPermission(actor, "SYSTEM_MANAGE");
    order.verify(directory).accountEmails(Set.of(target, missing));
  }
}
