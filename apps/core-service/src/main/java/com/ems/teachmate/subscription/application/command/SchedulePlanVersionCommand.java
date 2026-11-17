package com.ems.teachmate.subscription.application.command;

import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.PlanTerms;
import java.time.Instant;
import java.util.UUID;

public record SchedulePlanVersionCommand(
    PlanCode planCode,
    int expectedLatestVersion,
    PlanTerms terms,
    Instant effectiveFrom,
    String changeNote,
    UUID actor) {}
