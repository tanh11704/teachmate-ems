package com.ems.teachmate.subscription.domain.exception;

public class SubscriptionAccessDeniedException extends RuntimeException {
  public SubscriptionAccessDeniedException() {
    super("Bạn không có quyền xem quyền dùng gói trong không gian làm việc này.");
  }
}
