package com.ems.teachmate.identity.domain.model;

import java.time.Instant;
import java.util.UUID;

public record WorkspaceProfile(UUID id, String name, WorkspaceType type, Instant createdAt) {}
