package com.ems.teachmate.attempt.domain.exception;

public class AttemptException extends RuntimeException {
  private final AttemptError error;

  public AttemptException(AttemptError error) {
    this(error, null);
  }

  public AttemptException(AttemptError error, Throwable cause) {
    super(error.name(), cause);
    this.error = error;
  }

  public AttemptError error() {
    return error;
  }
}
