package com.ems.teachmate.subscription.domain.model;

public enum SubscriptionStatus {
  TRIAL,
  ACTIVE,
  PAUSED,
  EXPIRED,
  CANCELLED;

  public boolean isOpen() {
    return this == TRIAL || this == ACTIVE || this == PAUSED;
  }

  public boolean grantsPlan() {
    return this == TRIAL || this == ACTIVE;
  }
}
