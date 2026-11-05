package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.AccountDirectoryUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccountDirectoryService implements AccountDirectoryUseCase {
  private final AccountStore accounts;

  private final RbacStore permissions;
  private final MembershipStore memberships;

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
    java.util.List<Account> matched = accounts.findAllByEmailIn(normalizedEmails);
    java.util.List<UUID> ids = matched.stream().map(Account::id).toList();
    java.util.Set<UUID> eligible = memberships.eligibleClassroomStudents(ids);
    java.util.Set<UUID> suspended = memberships.suspendedAccounts(tenant.tenantId(), ids);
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
                        account.status()
                                == com.ems.teachmate.identity.domain.model.AccountStatus.ACTIVE
                            && eligible.contains(account.id()),
                        suspended.contains(account.id()))));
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
