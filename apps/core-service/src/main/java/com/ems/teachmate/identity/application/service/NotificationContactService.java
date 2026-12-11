package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.NotificationContactLookup;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationContactService implements NotificationContactLookup {
  private final AccountStore accounts;
  private final MembershipStore memberships;
  private final RbacStore permissions;

  @Transactional(readOnly = true)
  public Optional<String> verifiedEmail(UUID accountId) {
    boolean learner =
        memberships.findActiveByAccountId(accountId).stream()
            .filter(m -> "STUDENT".equals(m.role()))
            .anyMatch(
                m ->
                    permissions.hasEffectivePermission(
                        accountId, m.workspaceId(), "OWN_PROGRESS_READ"));
    if (!learner) return Optional.empty();
    return accounts
        .findById(accountId)
        .filter(a -> a.status() == AccountStatus.ACTIVE && a.emailVerifiedAt() != null)
        .map(Account::email);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<String> verifiedModerationEmail(UUID accountId) {
    return accounts
        .findById(accountId)
        .filter(account -> account.emailVerifiedAt() != null)
        .filter(
            account ->
                account.status() == AccountStatus.ACTIVE
                    || account.status() == AccountStatus.SUSPENDED)
        .map(Account::email);
  }
}
