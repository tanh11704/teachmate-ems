package com.ems.teachmate.subscription.domain.exception;

public class ActiveStudentSnapshotConflictException extends RuntimeException {
  public ActiveStudentSnapshotConflictException() {
    super("Số liệu học sinh hoạt động đã được thay đổi. Vui lòng tải lại dữ liệu.");
  }
}
