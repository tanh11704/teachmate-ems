package com.ems.teachmate.identity.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Membership(
    UUID id,
    UUID accountId,
    UUID workspaceId,
    String role,
    MembershipStatus status,
    Instant createdAt) {}
