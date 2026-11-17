package com.ems.teachmate.subscription.domain.exception;

public class SubscriptionNotApplicableException extends RuntimeException {
  public SubscriptionNotApplicableException() {
    super("Gói dịch vụ không áp dụng cho loại không gian làm việc này.");
  }
}
