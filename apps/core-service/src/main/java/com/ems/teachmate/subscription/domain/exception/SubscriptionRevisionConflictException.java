package com.ems.teachmate.subscription.domain.exception;

public class SubscriptionRevisionConflictException extends RuntimeException {
  public SubscriptionRevisionConflictException() {
    this(null);
  }

  public SubscriptionRevisionConflictException(Throwable cause) {
    super("Đăng ký dịch vụ đã được thay đổi. Vui lòng tải lại dữ liệu.", cause);
  }
}
