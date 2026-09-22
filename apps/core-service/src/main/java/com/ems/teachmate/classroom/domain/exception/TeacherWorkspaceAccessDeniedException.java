package com.ems.teachmate.classroom.domain.exception;

public class TeacherWorkspaceAccessDeniedException extends RuntimeException {
  public TeacherWorkspaceAccessDeniedException() {
    super("Bạn không có quyền quản lý lớp học trong không gian này.");
  }
}
