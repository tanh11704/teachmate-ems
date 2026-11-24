package com.ems.teachmate.identity.domain.exception;

public class InvalidPlatformAdminRequestException extends RuntimeException {
  private final String field;

  public InvalidPlatformAdminRequestException() {
    this("/", "Dữ liệu quản trị không hợp lệ.");
  }

  public InvalidPlatformAdminRequestException(String message) {
    this("/", message);
  }

  public InvalidPlatformAdminRequestException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
