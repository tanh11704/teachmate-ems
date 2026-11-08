package com.ems.teachmate.questionbank.domain.exception;

public class QuestionImportConflictException extends RuntimeException {
  public QuestionImportConflictException() {
    super("Khóa yêu cầu đã được dùng với tài liệu khác.");
  }
}
