package com.ems.teachmate.notification.infrastructure.messaging;

/** Deliberately omits the cause/raw event so framework retry logging cannot expose its payload. */
public class NotificationEventRejectedException extends RuntimeException {
  public NotificationEventRejectedException() {
    super("Không thể xử lý sự kiện thông báo. Cần thử lại hoặc đối soát nguồn.");
  }
}
