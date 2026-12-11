package com.ems.teachmate.notification.application.port.out;

public class NotificationMailDeliveryException extends RuntimeException {
  public NotificationMailDeliveryException() {
    super("Không thể gửi email thông báo.");
  }
}
