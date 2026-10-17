package com.ems.teachmate.classroom.domain.exception;

public class EnrollmentRejectedException extends RuntimeException {
  private final String code;

  public EnrollmentRejectedException(String code, String message) {
    super(message);
    this.code = code;
  }

  public static EnrollmentRejectedException invalidCode() {
    return new EnrollmentRejectedException(
        "CLASSROOM_JOIN_CODE_INVALID", "Mã tham gia không hợp lệ hoặc đã hết hạn.");
  }

  public String code() {
    return code;
  }
}
