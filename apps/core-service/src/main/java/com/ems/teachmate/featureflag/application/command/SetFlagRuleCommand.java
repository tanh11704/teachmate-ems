package com.ems.teachmate.featureflag.application.command;

import com.ems.teachmate.featureflag.domain.model.*;
import java.util.UUID;

public record SetFlagRuleCommand(
    FlagKey key,
    int expectedRevision,
    FlagEnvironment environment,
    UUID tenantId,
    FlagState state,
    String reason,
    UUID actor) {}
