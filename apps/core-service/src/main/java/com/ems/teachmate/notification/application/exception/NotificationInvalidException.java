package com.ems.teachmate.notification.application.exception;

public class NotificationInvalidException extends RuntimeException {
  private final String field;

  public NotificationInvalidException(String field) {
    super("Tham số phân trang không hợp lệ.");
    this.field = field;
  }

  public String field() {
    return field;
  }
}
