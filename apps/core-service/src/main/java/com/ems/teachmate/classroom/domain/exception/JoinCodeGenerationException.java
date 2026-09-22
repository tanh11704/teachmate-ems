package com.ems.teachmate.classroom.domain.exception;

public class JoinCodeGenerationException extends RuntimeException {
  public JoinCodeGenerationException() {
    super("Hệ thống chưa thể tạo mã tham gia lớp học duy nhất.");
  }
}
