package com.ems.teachmate.media.domain.model;

import java.time.Instant;
import java.util.UUID;

public record MediaAsset(
    UUID id,
    UUID ownerAccountId,
    UUID workspaceId,
    MediaPurpose purpose,
    String objectKey,
    String originalFilename,
    String contentType,
    long sizeBytes,
    Instant createdAt,
    Instant deletedAt) {}
