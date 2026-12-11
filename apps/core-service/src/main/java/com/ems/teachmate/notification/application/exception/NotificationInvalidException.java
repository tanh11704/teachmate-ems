package com.ems.teachmate.notification.application.exception;

public class NotificationInvalidException extends RuntimeException {
  private final String field;

  public NotificationInvalidException(String field) {
    this(field, "Tham số phân trang không hợp lệ.");
  }

  public NotificationInvalidException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
