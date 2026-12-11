package com.ems.teachmate.classroom.domain.exception;

public enum StudentGroupRejection {
  NAME_INVALID("STUDENT_GROUP_NAME_INVALID", "Tên nhóm phải có từ 1 đến 100 ký tự."),
  NAME_TAKEN("STUDENT_GROUP_NAME_TAKEN", "Lớp đã có nhóm trùng tên."),
  MEMBER_NOT_IN_CLASSROOM(
      "STUDENT_GROUP_MEMBER_NOT_IN_CLASSROOM", "Chỉ có thể thêm học sinh đang học trong lớp này.");
  private final String code;
  private final String message;

  StudentGroupRejection(String code, String message) {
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
