package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccountDirectoryService implements AccountDirectoryUseCase {
  private final AccountStore accounts;

  private final RbacStore permissions;
  private final MembershipStore memberships;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockClassroomMemberships(TenantContext tenant) {
    memberships.lockSeats(tenant.tenantId(), 3000);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, StudentIdentity> studentsByIds(
      TenantContext tenant, Collection<UUID> accountIds) {
    if (accountIds.isEmpty()
        || !permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_READ")
        || memberships.findActiveByAccountId(tenant.accountId()).stream()
            .noneMatch(m -> m.workspaceId().equals(tenant.tenantId()))) return Map.of();
    boolean includeEmail =
        permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_ROSTER_EMAIL_READ");
    return accounts.findAllById(accountIds).stream()
        .collect(
            Collectors.toMap(
                Account::id,
                account ->
                    new StudentIdentity(
                        account.displayName(),
                        maskEmail(account.email()),
                        includeEmail ? account.email() : null)));
  }

  @Override
  @Transactional(readOnly = true)
  public Map<String, StudentCandidate> studentsByEmails(
      TenantContext tenant, Collection<String> normalizedEmails) {
    if (normalizedEmails.isEmpty()
        || !permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_READ")
        || memberships.findActiveByAccountId(tenant.accountId()).stream()
            .noneMatch(m -> m.workspaceId().equals(tenant.tenantId()))) return Map.of();
    boolean includeEmail =
        permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_ROSTER_EMAIL_READ");
    List<Account> matched = accounts.findAllByEmailIn(normalizedEmails);
    List<UUID> ids = matched.stream().map(Account::id).toList();
    Set<UUID> eligible = memberships.eligibleClassroomStudents(ids);
    Set<UUID> suspended = memberships.suspendedAccounts(tenant.tenantId(), ids);
    return matched.stream()
        .collect(
            Collectors.toMap(
                Account::email,
                account ->
                    new StudentCandidate(
                        account.id(),
                        account.displayName(),
                        maskEmail(account.email()),
                        includeEmail ? account.email() : null,
                        account.status() == AccountStatus.ACTIVE && eligible.contains(account.id()),
                        suspended.contains(account.id()))));
  }

  @Override
  @Transactional(readOnly = true)
  public boolean canCollaborate(TenantContext tenant) {
    return canReadStaff(tenant)
        && memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER")
        && accounts.findAllById(List.of(tenant.accountId())).stream()
            .anyMatch(a -> a.status() == AccountStatus.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public boolean canReadClassrooms(TenantContext tenant) {
    return canReadStaff(tenant)
        && (memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "TEACHER")
            || memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_OWNER")
            || memberships.hasActiveRole(tenant.accountId(), tenant.tenantId(), "ORG_MANAGER"));
  }

  private boolean canReadStaff(TenantContext tenant) {
    return permissions.hasEffectivePermission(
            tenant.accountId(), tenant.tenantId(), "CLASSROOM_READ")
        && memberships.findActiveByAccountId(tenant.accountId()).stream()
            .anyMatch(m -> m.workspaceId().equals(tenant.tenantId()));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<StaffCandidate> teacherByEmail(TenantContext tenant, String normalizedEmail) {
    if (!canReadStaff(tenant)) return Optional.empty();
    return accounts.findAllByEmailIn(List.of(normalizedEmail)).stream()
        .findFirst()
        .map(
            account ->
                new StaffCandidate(
                    account.id(),
                    account.displayName(),
                    maskEmail(account.email()),
                    account.status() == AccountStatus.ACTIVE
                        && memberships.hasActiveRole(account.id(), tenant.tenantId(), "TEACHER")
                        && permissions.hasEffectivePermission(
                            account.id(), tenant.tenantId(), "CLASSROOM_READ"),
                    memberships.hasActiveRole(account.id(), tenant.tenantId(), "ORG_OWNER")
                        || memberships.hasActiveRole(
                            account.id(), tenant.tenantId(), "ORG_MANAGER")));
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, StaffIdentity> staffByIds(TenantContext tenant, Collection<UUID> ids) {
    if (ids.isEmpty() || !canReadStaff(tenant)) return Map.of();
    return accounts.findAllById(ids).stream()
        .collect(
            Collectors.toMap(
                Account::id, a -> new StaffIdentity(a.displayName(), maskEmail(a.email()))));
  }

  private static String maskEmail(String email) {
    if (email == null) return null;
    int separator = email.lastIndexOf('@');
    if (separator < 1 || separator == email.length() - 1) return null;
    String local = email.substring(0, separator);
    int visible = Math.min(2, local.codePointCount(0, local.length()) - 1);
    return local.substring(0, local.offsetByCodePoints(0, visible))
        + "***"
        + email.substring(separator);
  }
}
