package com.ems.teachmate.featureflag.application.exception;

public class InvalidFlagChangeQueryException extends RuntimeException {
  private final String field;

  public InvalidFlagChangeQueryException(String field, String message) {
    super(message);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
