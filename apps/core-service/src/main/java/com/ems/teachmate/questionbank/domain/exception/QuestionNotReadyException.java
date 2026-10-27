package com.ems.teachmate.questionbank.domain.exception;

public class QuestionNotReadyException extends RuntimeException {
  public QuestionNotReadyException() {
    super("Chỉ phiên bản Sẵn sàng có đáp án hợp lệ mới được phát hành.");
  }
}
