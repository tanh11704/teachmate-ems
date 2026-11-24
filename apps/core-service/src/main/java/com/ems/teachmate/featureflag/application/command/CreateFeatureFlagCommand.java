package com.ems.teachmate.featureflag.application.command;

import com.ems.teachmate.featureflag.domain.model.FlagKey;
import java.util.UUID;

public record CreateFeatureFlagCommand(
    FlagKey key, String name, String description, String reason, UUID actor) {}
