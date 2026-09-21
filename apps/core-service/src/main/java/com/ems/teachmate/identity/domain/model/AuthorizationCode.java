package com.ems.teachmate.identity.domain.model;

import java.time.Instant;
import java.util.UUID;

public record AuthorizationCode(
    UUID id,
    String codeHash,
    UUID accountId,
    Portal portal,
    String redirectUri,
    Instant expiresAt,
    Instant createdAt) {}
