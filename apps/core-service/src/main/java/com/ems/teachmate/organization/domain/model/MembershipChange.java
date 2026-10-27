package com.ems.teachmate.organization.domain.model;

import com.ems.teachmate.identity.domain.model.MembershipStatus;
import java.time.Instant;
import java.util.UUID;

public record MembershipChange(
    UUID id,
    UUID workspaceId,
    UUID membershipId,
    UUID targetAccountId,
    UUID actorAccountId,
    MembershipChangeType changeType,
    String previousRole,
    String newRole,
    MembershipStatus previousStatus,
    MembershipStatus newStatus,
    String reason,
    Instant changedAt) {}
