package com.ems.teachmate.subscription.domain.exception;

public class SubscriptionAlreadyOpenException extends RuntimeException {
  public SubscriptionAlreadyOpenException(Throwable cause) {
    super("Workspace đã có đăng ký dịch vụ đang mở.", cause);
  }
}
