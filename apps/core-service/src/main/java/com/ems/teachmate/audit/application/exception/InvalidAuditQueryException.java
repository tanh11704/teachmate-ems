package com.ems.teachmate.audit.application.exception;

public class InvalidAuditQueryException extends RuntimeException {
  private final String field;

  public InvalidAuditQueryException(String field) {
    super("Truy vấn audit không hợp lệ: " + field + ".");
    this.field = field;
  }

  public String field() {
    return field;
  }
}
