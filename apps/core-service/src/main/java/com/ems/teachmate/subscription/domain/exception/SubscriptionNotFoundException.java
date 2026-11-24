package com.ems.teachmate.subscription.domain.exception;

public class SubscriptionNotFoundException extends RuntimeException {
  public SubscriptionNotFoundException() {
    super("Không tìm thấy đăng ký dịch vụ.");
  }
}
