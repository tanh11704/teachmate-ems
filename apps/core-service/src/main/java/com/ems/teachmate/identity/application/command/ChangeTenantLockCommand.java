package com.ems.teachmate.identity.application.command;

import java.util.UUID;

public record ChangeTenantLockCommand(
    UUID actorId, UUID workspaceId, boolean lock, String reason, String correlationId) {}
