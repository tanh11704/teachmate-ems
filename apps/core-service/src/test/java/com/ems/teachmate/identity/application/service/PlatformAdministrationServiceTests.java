package com.ems.teachmate.identity.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.command.*;
import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.exception.*;
import com.ems.teachmate.identity.domain.model.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class PlatformAdministrationServiceTests {
  private final RbacStore rbac = mock(RbacStore.class);
  private final PlatformAdminStore directory = mock(PlatformAdminStore.class);
  private final PlatformAdminActionStore actions = mock(PlatformAdminActionStore.class);
  private final RefreshTokenStore sessions = mock(RefreshTokenStore.class);
  private final UUID actor = UUID.randomUUID(), target = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-11-23T01:00:00Z");
  private final PlatformAdministrationService service =
      new PlatformAdministrationService(
          rbac, directory, actions, sessions, Clock.fixed(now, ZoneOffset.UTC));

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
    verifyNoInteractions(actions, sessions);
    verify(directory, never()).saveAccountStatus(any(), any(), any());
  }

  @Test
  void forbidsSelfLock() {
    assertThatThrownBy(
            () ->
                service.changeAccountLock(
                    new ChangeAccountLockCommand(actor, actor, true, "Lý do", null)))
        .isInstanceOf(AdminSelfLockException.class);
    verifyNoInteractions(actions, sessions);
  }

  @Test
  void protectsLastAdminWithoutWrites() {
    when(rbac.lockActivePlatformAdminAccounts()).thenReturn(List.of(target));
    assertThatThrownBy(() -> service.changeAccountLock(command(true, "Lý do")))
        .isInstanceOf(LastPlatformAdminException.class);
    verify(directory, never()).saveAccountStatus(any(), any(), any());
    verifyNoInteractions(actions, sessions);
  }

  @Test
  void locksRevokesAndAppendsTrimmedReasonExactlyOnce() {
    service.changeAccountLock(command(true, "  Điều tra sự cố  "));
    verify(directory).saveAccountStatus(target, AccountStatus.SUSPENDED, now);
    verify(sessions).revokeAllForAccount(target, now);
    ArgumentCaptor<PlatformAdminAction> captured =
        ArgumentCaptor.forClass(PlatformAdminAction.class);
    verify(actions).append(captured.capture());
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
    verifyNoInteractions(actions, sessions);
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
    verifyNoInteractions(actions, sessions);
  }

  @Test
  void unlockDoesNotRestoreSessions() {
    when(directory.findAccountForUpdate(target))
        .thenReturn(Optional.of(account(AccountStatus.SUSPENDED)));
    service.changeAccountLock(command(false, "Lý do"));
    verify(directory).saveAccountStatus(target, AccountStatus.ACTIVE, now);
    verifyNoInteractions(sessions);
    verify(actions).append(any());
  }

  @Test
  void rejectsBadReasons() {
    for (String reason : new String[] {null, "", "  ", "x".repeat(501)})
      assertThatThrownBy(() -> service.changeAccountLock(command(true, reason)))
          .isInstanceOf(InvalidPlatformAdminRequestException.class);
    verifyNoInteractions(actions, sessions);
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
}
