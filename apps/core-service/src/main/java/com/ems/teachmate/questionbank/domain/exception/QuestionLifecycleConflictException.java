package com.ems.teachmate.questionbank.domain.exception;

public class QuestionLifecycleConflictException extends RuntimeException {
  public QuestionLifecycleConflictException() {
    super("Trạng thái hiện tại không cho phép thao tác này.");
  }
}
