package com.ems.teachmate.classroom.domain.model;

public enum RosterImportRowReason {
  INVITATION_READY("Sẽ tạo lời mời chờ học sinh chấp nhận."),
  CSV_UNSAFE_VALUE("Dòng chứa giá trị có thể thực thi công thức; không nhập dòng này."),
  EMAIL_INVALID("Địa chỉ email không hợp lệ."),
  DUPLICATE_IN_FILE("Email trùng với dòng trước trong tệp."),
  STUDENT_NOT_FOUND("Không tìm thấy tài khoản học sinh hợp lệ với email này."),
  STUDENT_SUSPENDED("Học sinh đang bị đình chỉ trong không gian lớp học."),
  ENROLLMENT_REMOVED("Học sinh đã bị gỡ; dùng Khôi phục trong danh sách học sinh."),
  ALREADY_ACTIVE("Học sinh đã tham gia lớp."),
  ALREADY_WITHDRAWN("Học sinh đã rời lớp; không tự động mời lại."),
  ALREADY_INVITED("Học sinh đã có lời mời còn hiệu lực."),
  INVITATION_CREATED("Đã tạo lời mời chờ học sinh chấp nhận.");
  private final String message;

  RosterImportRowReason(String message) {
    this.message = message;
  }

  public String message() {
    return message;
  }
}
