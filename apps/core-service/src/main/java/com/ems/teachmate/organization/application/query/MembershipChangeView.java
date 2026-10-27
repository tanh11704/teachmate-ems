package com.ems.teachmate.organization.application.query;

import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.organization.domain.model.MembershipChange;
import com.ems.teachmate.organization.domain.model.MembershipChangeType;
import java.time.Instant;
import java.util.UUID;

public record MembershipChangeView(
    UUID id,
    UUID membershipId,
    UUID actorAccountId,
    String actorEmail,
    MembershipChangeType changeType,
    String previousRole,
    String newRole,
    MembershipStatus previousStatus,
    MembershipStatus newStatus,
    String reason,
    Instant changedAt) {
  public static MembershipChangeView from(MembershipChange change, String email) {
    return new MembershipChangeView(
        change.id(),
        change.membershipId(),
        change.actorAccountId(),
        email,
        change.changeType(),
        change.previousRole(),
        change.newRole(),
        change.previousStatus(),
        change.newStatus(),
        change.reason(),
        change.changedAt());
  }
}
