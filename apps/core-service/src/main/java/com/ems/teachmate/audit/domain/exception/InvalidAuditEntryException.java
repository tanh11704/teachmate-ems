package com.ems.teachmate.audit.domain.exception;

public class InvalidAuditEntryException extends RuntimeException {
  private final String field;

  public InvalidAuditEntryException(String field) {
    super("Bản ghi audit không hợp lệ: " + field + ".");
    this.field = field;
  }

  public String field() {
    return field;
  }
}
