package com.ems.teachmate.moderation.application.command;

import com.ems.teachmate.moderation.domain.model.AppealOutcome;
import java.util.UUID;

public record ResolveAppealCommand(
    UUID actorId, UUID appealId, AppealOutcome outcome, String reason, String correlationId) {}
