package com.ems.teachmate.subscription.domain.exception;

public class SubscriptionTransitionException extends RuntimeException {
  public SubscriptionTransitionException() {
    super("Không thể chuyển trạng thái đăng ký dịch vụ.");
  }
}
