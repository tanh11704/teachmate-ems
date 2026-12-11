package com.ems.teachmate.attempt.domain.exception;

public class AttemptException extends RuntimeException {
  private final AttemptError error;
  private final String field;

  public AttemptException(AttemptError error) {
    this(error, null, null);
  }

  public AttemptException(AttemptError error, Throwable cause) {
    this(error, null, cause);
  }

  public AttemptException(AttemptError error, String field) {
    this(error, field, null);
  }

  private AttemptException(AttemptError error, String field, Throwable cause) {
    super(error.name(), cause);
    this.error = error;
    this.field = field;
  }

  public AttemptError error() {
    return error;
  }

  public String field() {
    return field;
  }
}
