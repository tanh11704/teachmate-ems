package com.ems.teachmate.classroom.domain.exception;

public class TeacherWorkspaceAccessDeniedException extends RuntimeException {
  public TeacherWorkspaceAccessDeniedException() {
    super("Bạn cần vai trò giáo viên hoặc quản lý tổ chức đang hoạt động để truy cập lớp học.");
  }
}
