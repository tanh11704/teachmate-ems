package com.ems.teachmate.organization.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Organization(
    UUID id,
    String name,
    String slug,
    String description,
    String contactEmail,
    String phone,
    String website,
    String address,
    UUID logoMediaId,
    Instant createdAt,
    Instant updatedAt) {}
