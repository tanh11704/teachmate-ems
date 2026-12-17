package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.domain.model.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AccountLookupService implements AccountLookupUseCase {
  private final AccountStore accounts;
  private final MembershipStore memberships;
  private final RbacStore permissions;
  private final WorkspaceStore workspaces;

  public AccountLookupService(
      AccountStore accounts,
      MembershipStore memberships,
      RbacStore permissions,
      WorkspaceStore workspaces) {
    this.accounts = accounts;
    this.memberships = memberships;
    this.permissions = permissions;
    this.workspaces = workspaces;
  }

  public boolean hasActiveMembership(UUID accountId, UUID workspaceId) {
    return activeAccount(accountId).isPresent()
        && memberships.findActiveByAccountId(accountId).stream()
            .anyMatch(m -> m.workspaceId().equals(workspaceId));
  }

  @Override
  public boolean hasActiveMembershipRow(UUID accountId, UUID workspaceId) {
    return memberships.hasActiveMembershipRow(accountId, workspaceId);
  }

  @Override
  public Set<UUID> activeMembershipAccountIds(UUID workspaceId) {
    return memberships.activeMembershipAccountIds(workspaceId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockWorkspaceMembershipChanges(UUID workspaceId) {
    memberships.lockSeats(workspaceId);
  }

  @Override
  public List<AccountSummary> activeAccountsWithPermission(UUID workspaceId, String permission) {
    return activeAccounts(permissions.findActiveAccountsWithPermission(workspaceId, permission))
        .values()
        .stream()
        .sorted(
            Comparator.comparing(
                    AccountSummary::displayName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(AccountSummary::email))
        .toList();
  }

  public long countActiveStaff(UUID workspaceId) {
    return memberships.countActiveStaff(workspaceId);
  }

  @Override
  public boolean hasEffectivePermission(UUID accountId, UUID workspaceId, String permission) {
    return permissions.hasEffectivePermission(accountId, workspaceId, permission);
  }

  @Override
  public Optional<WorkspaceType> workspaceType(UUID workspaceId) {
    return Optional.ofNullable(workspaces.findByIds(List.of(workspaceId)).get(workspaceId))
        .map(WorkspaceProfile::type);
  }

  @Override
  public Optional<UUID> platformWorkspaceId() {
    return workspaces.platformWorkspaceId();
  }

  @Override
  public Optional<Instant> emailVerifiedAt(UUID id) {
    return accounts
        .findById(id)
        .filter(a -> a.status() == AccountStatus.ACTIVE)
        .map(Account::emailVerifiedAt);
  }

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

  @Override
  public Map<UUID, String> accountDisplayNames(Collection<UUID> ids) {
    if (ids.isEmpty()) return Map.of();
    return accounts.findAllById(ids).stream()
        .filter(account -> account.displayName() != null)
        .collect(Collectors.toMap(Account::id, Account::displayName));
  }

  @Override
  public boolean hasActiveRole(UUID id, UUID workspace, String role) {
    return activeAccount(id).isPresent() && memberships.hasActiveRole(id, workspace, role);
  }

  public boolean hasActiveRoleAndPermission(
      UUID id, UUID workspace, String role, String permission) {
    return hasActiveRole(id, workspace, role)
        && permissions.hasEffectivePermission(id, workspace, permission);
  }

  public boolean isOrganizationWorkspace(UUID id) {
    WorkspaceProfile workspace = workspaces.findByIds(List.of(id)).get(id);
    return workspace != null && workspace.type() == WorkspaceType.ORGANIZATION;
  }
}
