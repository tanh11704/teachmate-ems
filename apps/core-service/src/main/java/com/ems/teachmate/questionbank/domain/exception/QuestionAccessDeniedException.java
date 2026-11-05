package com.ems.teachmate.questionbank.domain.exception;

public class QuestionAccessDeniedException extends RuntimeException {
  public QuestionAccessDeniedException() {
    super("Bạn không có quyền thao tác với ngân hàng câu hỏi trong không gian này.");
  }
}
