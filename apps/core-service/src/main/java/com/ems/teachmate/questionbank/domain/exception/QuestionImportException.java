package com.ems.teachmate.questionbank.domain.exception;

public class QuestionImportException extends RuntimeException {
  private final String code;

  public QuestionImportException(String message) {
    this("FILE_INVALID", message);
  }

  public QuestionImportException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
