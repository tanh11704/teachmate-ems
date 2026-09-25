package com.ems.teachmate.classroom.domain.exception;

public class ArchivedClassroomModificationException extends RuntimeException {
  public ArchivedClassroomModificationException() {
    super("Không thể chỉnh sửa lớp học đã được lưu trữ.");
  }
}
