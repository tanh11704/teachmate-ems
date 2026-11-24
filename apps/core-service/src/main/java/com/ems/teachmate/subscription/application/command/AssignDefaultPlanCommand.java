package com.ems.teachmate.subscription.application.command;

import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import java.util.UUID;

public record AssignDefaultPlanCommand(
    SubscriberKind subscriberKind, PlanCode planCode, UUID actor) {}
