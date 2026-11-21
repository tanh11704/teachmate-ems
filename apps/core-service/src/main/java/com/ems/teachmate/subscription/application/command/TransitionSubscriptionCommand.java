package com.ems.teachmate.subscription.application.command;

import java.time.Instant;
import java.util.UUID;

public record TransitionSubscriptionCommand(
    UUID subscriptionId, Type type, int expectedRevision, String reason, Instant termEndsAt) {
  public enum Type {
    ACTIVATE,
    RENEW,
    PAUSE,
    RESUME,
    CANCEL
  }
}
