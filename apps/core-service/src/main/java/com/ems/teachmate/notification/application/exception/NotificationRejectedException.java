package com.ems.teachmate.notification.application.exception;

public class NotificationRejectedException extends RuntimeException {
  private final boolean forbidden;

  public NotificationRejectedException(boolean forbidden) {
    super(
        forbidden
            ? "Bạn không có quyền xem thông báo."
            : "Không tìm thấy thông báo hoặc bạn không còn quyền xem.");
    this.forbidden = forbidden;
  }

  public boolean forbidden() {
    return forbidden;
  }
}
