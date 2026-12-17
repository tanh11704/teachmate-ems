package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.time.Instant;
import java.util.*;

public interface AccountLookupUseCase {
  boolean hasActiveMembership(UUID accountId, UUID workspaceId);

  boolean hasActiveMembershipRow(UUID accountId, UUID workspaceId);

  Set<UUID> activeMembershipAccountIds(UUID workspaceId);

  void lockWorkspaceMembershipChanges(UUID workspaceId);

  List<AccountSummary> activeAccountsWithPermission(UUID workspaceId, String permission);

  long countActiveStaff(UUID workspaceId);

  record AccountSummary(UUID id, String email, String displayName) {}

  Optional<AccountSummary> activeAccount(UUID accountId);

  Optional<Instant> emailVerifiedAt(UUID accountId);

  Map<UUID, AccountSummary> activeAccounts(Collection<UUID> accountIds);

  /** Display names for historical actors, including inactive accounts. */
  Map<UUID, String> accountDisplayNames(Collection<UUID> accountIds);

  boolean hasActiveRole(UUID accountId, UUID workspaceId, String role);

  boolean hasActiveRoleAndPermission(
      UUID accountId, UUID workspaceId, String role, String permission);

  boolean hasEffectivePermission(UUID accountId, UUID workspaceId, String permission);

  boolean isOrganizationWorkspace(UUID workspaceId);

  Optional<WorkspaceType> workspaceType(UUID workspaceId);

  Optional<UUID> platformWorkspaceId();
}
