package com.ems.teachmate.subscription.domain.model;

public enum SubscriptionChangeType {
  TRIAL_STARTED,
  ACTIVATED,
  RENEWED,
  PAUSED,
  RESUMED,
  CANCELLED,
  EXPIRED,
  PAYMENT_RECORDED,
  INVOICE_VOIDED
}
