package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.domain.model.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccountLookupService implements AccountLookupUseCase {
  private final AccountStore accounts;
  private final MembershipStore memberships;
  private final RbacStore permissions;
  private final WorkspaceStore workspaces;

  public Optional<AccountSummary> activeAccount(UUID id) {
    return accounts
        .findById(id)
        .filter(a -> a.status() == AccountStatus.ACTIVE)
        .map(a -> new AccountSummary(a.id(), a.email(), a.displayName()));
  }

  public Map<UUID, AccountSummary> activeAccounts(Collection<UUID> ids) {
    if (ids.isEmpty()) return Map.of();
    return accounts.findAllById(ids).stream()
        .filter(a -> a.status() == AccountStatus.ACTIVE)
        .collect(
            Collectors.toMap(
                Account::id, a -> new AccountSummary(a.id(), a.email(), a.displayName())));
  }

  public boolean hasActiveRoleAndPermission(
      UUID id, UUID workspace, String role, String permission) {
    return activeAccount(id).isPresent()
        && memberships.hasActiveRole(id, workspace, role)
        && permissions.hasEffectivePermission(id, workspace, permission);
  }

  public boolean isOrganizationWorkspace(UUID id) {
    WorkspaceProfile workspace = workspaces.findByIds(List.of(id)).get(id);
    return workspace != null && workspace.type() == WorkspaceType.ORGANIZATION;
  }
}
