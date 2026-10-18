package com.ems.teachmate.classroom.domain.exception;

public class EnrollmentRejectedException extends RuntimeException {
  private final EnrollmentRejection reason;

  public EnrollmentRejectedException(EnrollmentRejection reason) {
    super(reason.message());
    this.reason = reason;
  }

  public String code() {
    return reason.code();
  }

  public EnrollmentRejection reason() {
    return reason;
  }

  public static EnrollmentRejectedException invalidCode() {
    return new EnrollmentRejectedException(EnrollmentRejection.INVALID_CODE);
  }
}
