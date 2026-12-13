package com.ems.teachmate.questionbank.domain.exception;

public class QuestionCorrectionException extends RuntimeException {
  public enum Error {
    VERSION_INVALID,
    KEY_INCOMPATIBLE,
    TYPE_UNSUPPORTED
  }

  private final Error error;

  public QuestionCorrectionException(Error error) {
    super(error.name());
    this.error = error;
  }

  public Error error() {
    return error;
  }
}
