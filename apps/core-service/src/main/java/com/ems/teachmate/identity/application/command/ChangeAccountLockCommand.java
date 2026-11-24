package com.ems.teachmate.identity.application.command;

import java.util.UUID;

public record ChangeAccountLockCommand(
    UUID actorId, UUID accountId, boolean lock, String reason, String correlationId) {}
