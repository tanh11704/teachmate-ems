package com.ems.teachmate.organization.application.query;

import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import java.time.Instant;
import java.util.UUID;

public record MemberView(
    UUID membershipId,
    UUID accountId,
    String email,
    String displayName,
    String role,
    MembershipStatus status,
    Instant createdAt) {
  public static MemberView from(Membership membership, Account account) {
    return new MemberView(
        membership.id(),
        membership.accountId(),
        account.email(),
        account.displayName(),
        membership.role(),
        membership.status(),
        membership.createdAt());
  }
}
