package com.ems.teachmate.moderation.application.command;

import java.util.UUID;

public record SubmitAppealCommand(UUID actorId, UUID decisionId, String statement) {}
