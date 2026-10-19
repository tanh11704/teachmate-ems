package com.ems.teachmate.questionbank.domain.exception;

public class InvalidQuestionUsageQueryException extends RuntimeException {
  public InvalidQuestionUsageQueryException() {
    super("Trang phải từ 0 và kích thước trang từ 1 đến 100.");
  }
}
