package com.ems.teachmate.questionbank.domain.exception;

public class QuestionVersionConflictException extends RuntimeException {
  public QuestionVersionConflictException() {
    super("Câu hỏi đã được cập nhật ở một phiên làm việc khác. Vui lòng tải lại dữ liệu.");
  }
}
