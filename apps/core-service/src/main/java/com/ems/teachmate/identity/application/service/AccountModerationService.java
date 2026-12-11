package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.AccountModerationPort;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.PlatformAdminStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.exception.PlatformAdminAccessDeniedException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import java.time.Clock;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountModerationService implements AccountModerationPort {
  private final AccountStore accounts;
  private final PlatformAdminStore administration;
  private final RbacStore rbac;
  private final Clock clock;

  public AccountModerationService(
      AccountStore accounts, PlatformAdminStore administration, RbacStore rbac, Clock clock) {
    this.accounts = accounts;
    this.administration = administration;
    this.rbac = rbac;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, AccountDisplay> accounts(Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    return accounts.findAllById(ids).stream()
        .collect(
            Collectors.toMap(
                Account::id,
                account -> new AccountDisplay(account.displayName(), account.status().name())));
  }

  @Override
  @Transactional(readOnly = true)
  public Map<UUID, String> moderatorEmails(UUID actorId, Collection<UUID> ids) {
    requireModerator(actorId);
    return ids.isEmpty() ? Map.of() : administration.accountEmails(ids);
  }

  @Override
  @Transactional(readOnly = true)
  public boolean hasPlatformPermission(UUID actorId, String permission) {
    return rbac.hasPlatformPermission(actorId, permission);
  }

  @Override
  @Transactional(readOnly = true)
  public boolean canReport(UUID accountId) {
    return accounts
        .findById(accountId)
        .filter(
            account ->
                account.status() == AccountStatus.ACTIVE && account.emailVerifiedAt() != null)
        .isPresent();
  }

  @Override
  @Transactional
  public boolean clearAvatar(UUID actorId, UUID targetId) {
    requireModerator(actorId);
    return administration.clearAvatar(targetId, clock.instant());
  }

  private void requireModerator(UUID actorId) {
    if (!hasPlatformPermission(actorId, MODERATION_MANAGE)) {
      throw new PlatformAdminAccessDeniedException();
    }
  }
}
