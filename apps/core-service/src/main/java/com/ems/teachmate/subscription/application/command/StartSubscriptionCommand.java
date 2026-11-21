package com.ems.teachmate.subscription.application.command;

import com.ems.teachmate.subscription.domain.model.PlanCode;
import java.time.Instant;
import java.util.UUID;

public record StartSubscriptionCommand(
    UUID workspaceId, Action action, PlanCode planCode, Instant termEndsAt, String reason) {
  public enum Action {
    TRIAL,
    ACTIVATE
  }
}
