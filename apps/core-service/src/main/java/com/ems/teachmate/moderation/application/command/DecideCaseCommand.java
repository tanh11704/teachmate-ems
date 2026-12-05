package com.ems.teachmate.moderation.application.command;

import com.ems.teachmate.moderation.domain.model.ModerationAction;
import java.util.UUID;

public record DecideCaseCommand(
    UUID actorId,
    UUID caseId,
    ModerationAction action,
    String reason,
    Integer expectedVersion,
    String correlationId) {}
