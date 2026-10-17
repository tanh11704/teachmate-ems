package com.ems.teachmate.classroom.domain.exception;

public class EnrollmentRejectedException extends RuntimeException {
  private final String code;

  public EnrollmentRejectedException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
