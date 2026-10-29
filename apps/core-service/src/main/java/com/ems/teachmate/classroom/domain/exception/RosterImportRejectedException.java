package com.ems.teachmate.classroom.domain.exception;

public class RosterImportRejectedException extends RuntimeException {
  private final String code;
  private final String field;

  public RosterImportRejectedException(String code, String field, String message) {
    super(message);
    this.code = code;
    this.field = field;
  }

  public String code() {
    return code;
  }

  public String field() {
    return field;
  }
}
