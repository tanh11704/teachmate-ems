package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.PlanAudienceMismatchException;

public enum PlanAudience {
  TEACHER(SubscriberKind.PERSONAL),
  CENTER(SubscriberKind.ORGANIZATION),
  ENTERPRISE(SubscriberKind.ORGANIZATION);

  private final SubscriberKind subscriberKind;

  PlanAudience(SubscriberKind subscriberKind) {
    this.subscriberKind = subscriberKind;
  }

  public boolean appliesTo(SubscriberKind kind) {
    return subscriberKind == kind;
  }

  public void requireAppliesTo(SubscriberKind kind) {
    if (!appliesTo(kind)) {
      throw new PlanAudienceMismatchException();
    }
  }
}
