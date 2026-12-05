package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.application.query.*;
import com.ems.teachmate.identity.domain.model.*;
import java.time.Instant;
import java.util.*;

public interface PlatformAdminStore {
  List<AdminAccountSummary> searchAccounts(String query, AccountStatus status, int limit);

  List<AdminTenantSummary> searchTenants(
      String query, WorkspaceType type, WorkspaceStatus status, int limit);

  Optional<AdminAccountSummary> findAccountForUpdate(UUID id);

  Optional<UUID> currentLockAction(UUID id);

  void saveAccountStatus(UUID id, AccountStatus status, Instant now, UUID lockActionId);

  boolean clearAvatar(UUID id, Instant now);

  Optional<AdminTenantSummary> findTenantForUpdate(UUID id);

  void saveTenantStatus(UUID id, WorkspaceStatus status);

  Optional<AccountScopeView> accountScope(UUID id);

  Optional<TenantScopeView> tenantScope(UUID id);

  Map<UUID, String> accountEmails(Collection<UUID> ids);
}
