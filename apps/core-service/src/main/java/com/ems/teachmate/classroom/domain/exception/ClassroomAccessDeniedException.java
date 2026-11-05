package com.ems.teachmate.classroom.domain.exception;

public class ClassroomAccessDeniedException extends RuntimeException {
  public ClassroomAccessDeniedException() {
    super("Bạn không có quyền truy cập lớp học trong không gian này.");
  }
}
