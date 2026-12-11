package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.identity.application.command.*;
import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.model.*;
import java.util.*;

public interface PlatformAdministrationUseCase {
  List<AdminAccountSummary> searchAccounts(
      UUID actorId, String query, AccountStatus status, int limit);

  List<AdminTenantSummary> searchTenants(
      UUID actorId, String query, WorkspaceType type, WorkspaceStatus status, int limit);

  AccountScopeView accountScope(UUID actorId, UUID accountId);

  TenantScopeView tenantScope(UUID actorId, UUID workspaceId);

  /** An unlock guarded by an earlier lock action returns null if that lock is no longer current. */
  PlatformAdminActionView changeAccountLock(ChangeAccountLockCommand command);

  PlatformAdminActionView changeTenantLock(ChangeTenantLockCommand command);

  PlatformAdminActionPage listActions(
      UUID actorId, UUID accountId, UUID workspaceId, int limit, PlatformAdminActionCursor cursor);

  void requirePlatformAdmin(UUID actorId);

  Map<UUID, String> accountEmails(UUID actorId, Collection<UUID> accountIds);
}
