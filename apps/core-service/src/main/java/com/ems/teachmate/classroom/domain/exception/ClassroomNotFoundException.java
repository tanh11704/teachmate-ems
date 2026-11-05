package com.ems.teachmate.classroom.domain.exception;

public class ClassroomNotFoundException extends RuntimeException {
  public ClassroomNotFoundException() {
    super("Không tìm thấy lớp học trong không gian hiện tại.");
  }
}
