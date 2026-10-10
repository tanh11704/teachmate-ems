package com.ems.teachmate.questionbank.domain.exception;

public class UnsupportedQuestionVisibilityException extends RuntimeException {
  public UnsupportedQuestionVisibilityException() {
    super("Nội dung cấp phép chỉ có thể được cấp bởi marketplace sau khi kiểm tra entitlement.");
  }
}
