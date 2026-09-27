package com.ems.teachmate.questionbank.domain.exception;

public class QuestionNotFoundException extends RuntimeException {
  public QuestionNotFoundException() {
    super("Không tìm thấy câu hỏi trong không gian làm việc hiện tại.");
  }
}
