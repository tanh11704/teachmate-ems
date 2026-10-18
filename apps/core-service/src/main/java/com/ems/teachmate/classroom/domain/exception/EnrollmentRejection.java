package com.ems.teachmate.classroom.domain.exception;

public enum EnrollmentRejection {
  INVALID_CODE("CLASSROOM_JOIN_CODE_INVALID", "Mã tham gia không hợp lệ hoặc đã hết hạn."),
  STUDENT_REQUIRED(
      "CLASSROOM_JOIN_FORBIDDEN", "Bạn cần tư cách học sinh đang hoạt động để tham gia lớp."),
  STUDENT_SUSPENDED(
      "CLASSROOM_JOIN_FORBIDDEN", "Tư cách thành viên của bạn tại lớp học này đã bị đình chỉ."),
  CLASSROOM_ARCHIVED("CLASSROOM_ARCHIVED", "Lớp học đã được lưu trữ, không thể tham gia."),
  CLASSROOM_FULL("CLASSROOM_FULL", "Lớp học đã đủ số lượng học sinh."),
  ENROLLMENT_INACTIVE(
      "CLASSROOM_ENROLLMENT_INACTIVE",
      "Bạn đã rời hoặc đã được gỡ khỏi lớp. Không thể tự tham gia lại bằng mã."),
  CAPACITY_TOO_SMALL(
      "CLASSROOM_CAPACITY_TOO_SMALL", "Sĩ số tối đa không thể nhỏ hơn số học sinh đang tham gia.");
  private final String code;
  private final String message;

  EnrollmentRejection(String code, String message) {
    this.code = code;
    this.message = message;
  }

  public String code() {
    return code;
  }

  public String message() {
    return message;
  }
}
