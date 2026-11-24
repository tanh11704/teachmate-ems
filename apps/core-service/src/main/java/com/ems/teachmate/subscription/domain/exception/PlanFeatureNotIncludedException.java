package com.ems.teachmate.subscription.domain.exception;

import com.ems.teachmate.subscription.domain.model.FeatureCode;

public class PlanFeatureNotIncludedException extends RuntimeException {
  private final String planName;
  private final FeatureCode feature;

  public PlanFeatureNotIncludedException(String planName, FeatureCode feature) {
    super(
        "Gói "
            + planName
            + " chưa bao gồm tính năng "
            + feature.displayName()
            + ". Hãy liên hệ chủ không gian làm việc để nâng cấp gói.");
    this.planName = planName;
    this.feature = feature;
  }

  public String planName() {
    return planName;
  }

  public FeatureCode feature() {
    return feature;
  }
}
