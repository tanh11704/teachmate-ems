package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.command.*;
import com.ems.teachmate.identity.application.port.in.PlatformAdministrationUseCase;
import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.exception.*;
import com.ems.teachmate.identity.domain.model.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
public class PlatformAdministrationService implements PlatformAdministrationUseCase {
  private final RbacStore rbac;
  private final PlatformAdminStore directory;
  private final PlatformAdminActionStore actions;
  private final RefreshTokenStore sessions;
  private final Clock clock;

  private void requirePlatformAdmin(UUID actor) {
    if (!rbac.hasPlatformPermission(actor, "SYSTEM_MANAGE"))
      throw new PlatformAdminAccessDeniedException();
  }

  private void limit(int value, int max) {
    if (value < 1 || value > max)
      throw new InvalidPlatformAdminRequestException(
          "/limit", "Số lượng bản ghi phải từ 1 đến " + max + ".");
  }

  private String query(String q, boolean filtered) {
    String text = q == null ? "" : q.trim();
    if ((!filtered && text.length() < 2) || text.length() > 254)
      throw new InvalidPlatformAdminRequestException(
          "/q", "Nhập ít nhất 2 ký tự tìm kiếm hoặc chọn bộ lọc.");
    return text;
  }

  private String reason(String value) {
    if (value == null || value.trim().isEmpty() || value.trim().length() > 500)
      throw new InvalidPlatformAdminRequestException(
          "/reason", "Lý do không được để trống và tối đa 500 ký tự.");
    return value.trim();
  }

  @Transactional(readOnly = true)
  public List<AdminAccountSummary> searchAccounts(
      UUID actorId, String q, AccountStatus status, int limit) {
    requirePlatformAdmin(actorId);
    limit(limit, 50);
    return directory.searchAccounts(query(q, status != null), status, limit);
  }

  @Transactional(readOnly = true)
  public List<AdminTenantSummary> searchTenants(
      UUID actorId, String q, WorkspaceType type, WorkspaceStatus status, int limit) {
    requirePlatformAdmin(actorId);
    limit(limit, 50);
    return directory.searchTenants(query(q, type != null || status != null), type, status, limit);
  }

  @Transactional(readOnly = true)
  public AccountScopeView accountScope(UUID actorId, UUID id) {
    requirePlatformAdmin(actorId);
    AccountScopeView scope =
        directory.accountScope(id).orElseThrow(AdminTargetNotFoundException::new);
    return new AccountScopeView(
        scope.summary(),
        scope.platformAdmin(),
        scope.memberships(),
        scope.effectivePermissionsByWorkspace(),
        actions.latestFor(id, null));
  }

  @Transactional(readOnly = true)
  public TenantScopeView tenantScope(UUID actorId, UUID id) {
    requirePlatformAdmin(actorId);
    TenantScopeView scope =
        directory.tenantScope(id).orElseThrow(AdminTargetNotFoundException::new);
    return new TenantScopeView(
        scope.summary(),
        scope.memberCountsByRole(),
        scope.memberCountsByStatus(),
        scope.owners(),
        actions.latestFor(null, id));
  }

  @Transactional
  public PlatformAdminActionView changeAccountLock(ChangeAccountLockCommand command) {
    requirePlatformAdmin(command.actorId());
    String reason = reason(command.reason());
    if (command.lock() && command.actorId().equals(command.accountId()))
      throw new AdminSelfLockException();
    List<UUID> admins = rbac.lockActivePlatformAdminAccounts();
    requirePlatformAdmin(command.actorId());
    AdminAccountSummary target =
        directory
            .findAccountForUpdate(command.accountId())
            .orElseThrow(AdminTargetNotFoundException::new);
    AccountStatus expected = command.lock() ? AccountStatus.ACTIVE : AccountStatus.SUSPENDED;
    if (target.status() != expected) throw new AdminStateConflictException();
    if (command.lock() && admins.contains(target.id()) && admins.size() <= 1)
      throw new LastPlatformAdminException();
    AccountStatus next = command.lock() ? AccountStatus.SUSPENDED : AccountStatus.ACTIVE;
    Instant now = clock.instant();
    directory.saveAccountStatus(target.id(), next, now);
    if (command.lock()) sessions.revokeAllForAccount(target.id(), now);
    return actions.append(
        new PlatformAdminAction(
            UUID.randomUUID(),
            command.actorId(),
            command.lock()
                ? PlatformAdminActionType.ACCOUNT_LOCKED
                : PlatformAdminActionType.ACCOUNT_UNLOCKED,
            target.id(),
            null,
            expected.name(),
            next.name(),
            reason,
            command.correlationId(),
            now));
  }

  @Transactional
  public PlatformAdminActionView changeTenantLock(ChangeTenantLockCommand command) {
    requirePlatformAdmin(command.actorId());
    String reason = reason(command.reason());
    // Match account-write lock order and recheck the actor after waiting.
    rbac.lockActivePlatformAdminAccounts();
    requirePlatformAdmin(command.actorId());
    AdminTenantSummary target =
        directory
            .findTenantForUpdate(command.workspaceId())
            .orElseThrow(AdminTargetNotFoundException::new);
    if (target.type() != WorkspaceType.PERSONAL && target.type() != WorkspaceType.ORGANIZATION)
      throw new TenantLockNotAllowedException();
    WorkspaceStatus expected = command.lock() ? WorkspaceStatus.ACTIVE : WorkspaceStatus.SUSPENDED;
    if (target.status() != expected) throw new AdminStateConflictException();
    WorkspaceStatus next = command.lock() ? WorkspaceStatus.SUSPENDED : WorkspaceStatus.ACTIVE;
    directory.saveTenantStatus(target.id(), next);
    return actions.append(
        new PlatformAdminAction(
            UUID.randomUUID(),
            command.actorId(),
            command.lock()
                ? PlatformAdminActionType.TENANT_LOCKED
                : PlatformAdminActionType.TENANT_UNLOCKED,
            null,
            target.id(),
            expected.name(),
            next.name(),
            reason,
            command.correlationId(),
            clock.instant()));
  }

  @Transactional(readOnly = true)
  public PlatformAdminActionPage listActions(
      UUID actorId, UUID accountId, UUID workspaceId, int limit, PlatformAdminActionCursor cursor) {
    requirePlatformAdmin(actorId);
    limit(limit, 100);
    return actions.find(accountId, workspaceId, limit, cursor);
  }
}
