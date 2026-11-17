package com.ems.teachmate.subscription.application.command;

import com.ems.teachmate.subscription.domain.model.PlanAudience;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.PlanTerms;
import java.time.Instant;
import java.util.UUID;

public record CreatePlanCommand(
    PlanCode code,
    String name,
    PlanAudience audience,
    PlanTerms terms,
    Instant effectiveFrom,
    String changeNote,
    UUID actor) {}
